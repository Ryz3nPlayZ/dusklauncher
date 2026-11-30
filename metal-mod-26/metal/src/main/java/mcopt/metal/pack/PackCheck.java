package mcopt.metal.pack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Offline check of a whole shader pack: compiles every program in every dimension folder to MSL, validates the MSL with Apple's
 * Metal compiler, and prints what passed and why the rest failed. No game needed.
 * <p>
 * {@code PackCheck <pack.zip|pack folder> <output folder> [program-name-filter]}
 */
public final class PackCheck {
	private record Job(String root, String name, String vsh, String fsh, String csh, String gsh) {
		String label() {
			return (this.root.isEmpty() ? "" : this.root + "/") + this.name;
		}
	}

	private PackCheck() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length < 2) {
			System.err.println("usage: PackCheck <pack> <output folder> [filter]");
			System.exit(2);
		}
		Path packPath = Path.of(args[0]);
		Path outDir = Path.of(args[1]);
		String filter = args.length > 2 ? args[2] : null;
		Files.createDirectories(outDir);
		long start = System.nanoTime();
		Map<String, String> failures = new ConcurrentHashMap<>();
		Map<String, List<String>> warnings = new ConcurrentHashMap<>();
		List<Path> metalFiles = Collections.synchronizedList(new ArrayList<>());
		Map<Path, String> metalOwner = new ConcurrentHashMap<>();
		List<Job> jobs = new ArrayList<>();
		Map<String, String> skipped = new TreeMap<>();
		int threads = Math.max(2, Runtime.getRuntime().availableProcessors());
		try (PackSource pack = PackSource.open(packPath)) {
			PackOptions options = PackOptions.scan(pack);
			PackProperties props = PackProperties.read(pack, "shaders.properties", options.macros(PackMacros.standard(null)));
			List<String> roots = new ArrayList<>();
			roots.add("");
			for (String f : pack.folders()) if (f.startsWith("world")) roots.add(f);
			for (String root : roots) {
				TreeSet<String> names = new TreeSet<>();
				TreeSet<String> files = pack.list(root);
				for (String file : files) {
					int dot = file.lastIndexOf('.');
					if (dot < 0) continue;
					String ext = file.substring(dot + 1);
					if (ext.equals("vsh") || ext.equals("fsh") || ext.equals("csh") || ext.equals("gsh")) names.add(file.substring(0, dot));
				}
				String prefix = root.isEmpty() ? "" : root + "/";
				for (String name : names) {
					if (filter != null && !name.contains(filter)) continue;
					String label = prefix + name;
					if (name.startsWith("dh_")) {
						skipped.put(label, "Distant Horizons program (only used with DH installed)");
						continue;
					}
					if (name.startsWith("clrwl_")) {
						skipped.put(label, "Colorwheel program (only used with Flywheel/Colorwheel installed)");
						continue;
					}
					if (!props.programEnabled(label)) {
						skipped.put(label, "turned off by shaders.properties with the default options");
						continue;
					}
					jobs.add(new Job(root, name, path(files, prefix, name, "vsh"), path(files, prefix, name, "fsh"), path(files, prefix, name, "csh"),
						path(files, prefix, name, "gsh")));
				}
			}
			System.out.println(pack.name() + ": " + options.defaults.size() + " defines, " + skipped.size() + " programs skipped");
			System.out.println(pack.name() + ": " + jobs.size() + " programs in " + (int) jobs.stream().map(Job::root).distinct().count() + " folders");

			PackCompiler compiler = new PackCompiler();
			Map<String, String> macros = PackMacros.standard(null);
			ExecutorService pool = Executors.newFixedThreadPool(threads);
			try {
				List<Future<?>> futures = new ArrayList<>();
				for (Job job : jobs) {
					futures.add(pool.submit(() -> {
						try {
							List<PackCompiler.Program> programs = new ArrayList<>();
							if (job.vsh != null || job.fsh != null) {
								programs.add(compiler.compileGraphics(pack, job.name, job.vsh, job.fsh, macros));
								if (job.vsh == null || job.fsh == null) {
									warnings.computeIfAbsent(job.label(), k -> Collections.synchronizedList(new ArrayList<>()))
										.add("only a " + (job.vsh == null ? "fragment" : "vertex") + " shader: Iris skips this program");
								}
							}
							if (job.csh != null) programs.add(compiler.compileCompute(pack, job.name, job.csh, macros));
							if (job.gsh != null) {
								warnings.computeIfAbsent(job.label(), k -> Collections.synchronizedList(new ArrayList<>()))
									.add("geometry shader not supported yet (Metal has none)");
							}
							for (PackCompiler.Program program : programs) {
								if (!program.warnings().isEmpty()) {
									warnings.computeIfAbsent(job.label(), k -> Collections.synchronizedList(new ArrayList<>())).addAll(program.warnings());
								}
								for (PackCompiler.Stage s : program.stages()) {
									Path dir = outDir.resolve(job.root.isEmpty() ? "_root" : job.root);
									Files.createDirectories(dir);
									String base = job.name + "." + s.stage().extension;
									Files.writeString(dir.resolve(base + ".glsl"), s.glsl(), StandardCharsets.UTF_8);
									Path metal = dir.resolve(base + ".metal");
									Files.writeString(metal, s.msl(), StandardCharsets.UTF_8);
									metalFiles.add(metal);
									metalOwner.put(metal, job.label());
									long realSamplers = s.textures().stream().filter(t -> !t.storage() && !t.constexprSampler()).count();
									if (realSamplers > 16) failures.putIfAbsent(job.label(), s.stage() + ": " + realSamplers + " runtime samplers (Metal allows 16)");
								}
							}
						} catch (PackException | IllegalStateException | IOException e) {
							failures.put(job.label(), e.getMessage() == null ? e.toString() : e.getMessage());
						} catch (Throwable t) {
							failures.put(job.label(), t.toString());
						}
						return null;
					}));
				}
				for (Future<?> f : futures) f.get();

				// validate the MSL the way the driver will see it
				List<Future<?>> checks = new ArrayList<>();
				for (Path metal : metalFiles) {
					checks.add(pool.submit(() -> {
						Path air = metal.resolveSibling(metal.getFileName() + ".air");
						Process p = new ProcessBuilder("xcrun", "-sdk", "macosx", "metal", "-c", "-std=metal3.0", "-w", metal.toString(), "-o", air.toString())
							.redirectErrorStream(true).start();
						String log = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
						if (p.waitFor() != 0) {
							String first = log.lines().filter(l -> l.contains("error:")).findFirst().orElse(log.strip());
							failures.putIfAbsent(metalOwner.get(metal), "metal: " + first.replace(outDir.toString() + "/", ""));
						}
						Files.deleteIfExists(air);
						return null;
					}));
				}
				for (Future<?> f : checks) f.get();
			} finally {
				pool.shutdown();
				compiler.close();
			}
		}

		Map<String, String> sorted = new TreeMap<>(failures);
		int ok = 0;
		for (Job job : jobs) if (!failures.containsKey(job.label())) ok++;
		for (Map.Entry<String, List<String>> w : new TreeMap<>(warnings).entrySet()) {
			for (String line : new TreeSet<>(w.getValue())) System.out.println("  warn " + w.getKey() + ": " + line);
		}
		for (Map.Entry<String, String> sk : skipped.entrySet()) System.out.println("  skip " + sk.getKey() + ": " + sk.getValue());
		for (Map.Entry<String, String> f : sorted.entrySet()) {
			String msg = f.getValue();
			int nl = msg.indexOf('\n');
			String head = nl < 0 ? msg : msg.substring(0, nl) + " (+" + msg.lines().count() + " lines)";
			System.out.println("  FAIL " + f.getKey() + ": " + head);
		}
		Files.writeString(outDir.resolve("failures.txt"), String.join("\n\n", sorted.entrySet().stream().map(e -> e.getKey() + ":\n" + e.getValue()).toList()));
		System.out.printf("%d/%d programs compile to valid Metal (%.1fs); full errors in %s%n", ok, jobs.size(), (System.nanoTime() - start) / 1e9,
			outDir.resolve("failures.txt"));
	}

	private static String path(TreeSet<String> files, String prefix, String name, String ext) {
		return files.contains(name + "." + ext) ? prefix + name + "." + ext : null;
	}
}
