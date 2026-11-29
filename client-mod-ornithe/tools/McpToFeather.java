// Rewrites client-mod-189's sources (MCP stable 22 names, Forge 1.8.9) into
// Feather names for the Ornithe build. Every Minecraft reference is resolved by
// javac against the MCP-named game jar, so overloads, inherited members and
// overrides map exactly; mixin target strings are remapped against the
// @Mixin target. Forge's own API is left as it is for the hand port.
//
// The names are joined through the obfuscated ones:
//   MCP tiny (official, intermediary, named) -> Calamus gen2 (official, intermediary)
//   -> Feather gen2 (intermediary, named)
//
// java tools/McpToFeather.java <mcp.tiny> <calamus.tiny> <feather.tiny> <classpath> <src dir> <out dir>
// It prints what it couldn't map; those are Forge additions to game classes.

import com.sun.source.tree.*;
import com.sun.source.util.*;
import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.lang.model.util.*;
import javax.tools.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

public class McpToFeather {
    /** MCP internal class name -> Feather internal class name */
    static final Map<String, String> CLS = new HashMap<>();
    /** "owner.name(desc)ret" in MCP names -> Feather method name */
    static final Map<String, String> METHODS = new HashMap<>();
    /** "owner.name" in MCP names -> Feather field name */
    static final Map<String, String> FIELDS = new HashMap<>();
    /** "owner.name" -> the MCP descriptors of that name's overloads */
    static final Map<String, List<String>> OVERLOADS = new HashMap<>();
    static final Set<String> MISSED = new TreeSet<>();

    record Member(String owner, boolean method, String name, String desc, String[] names) {}

    static Map<String, String[]> classes(List<String> lines) {
        Map<String, String[]> out = new HashMap<>();
        for (String l : lines) if (l.startsWith("c\t")) { String[] p = l.split("\t", -1); out.put(p[1], Arrays.copyOfRange(p, 1, p.length)); }
        return out;
    }

    static List<Member> members(List<String> lines) {
        List<Member> out = new ArrayList<>();
        String owner = null;
        for (String l : lines) {
            if (l.startsWith("c\t")) owner = l.split("\t", -1)[1];
            else if (l.startsWith("\tm\t") || l.startsWith("\tf\t")) {
                String[] p = l.substring(1).split("\t", -1);
                out.add(new Member(owner, p[0].equals("m"), p[2], p[1], Arrays.copyOfRange(p, 2, p.length)));
            }
        }
        return out;
    }

    static final Pattern DESC_CLASS = Pattern.compile("L([^;<]+);");

    static String mapDesc(String desc, Map<String, String> map) {
        Matcher m = DESC_CLASS.matcher(desc);
        StringBuilder sb = new StringBuilder();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement("L" + map.getOrDefault(m.group(1), m.group(1)) + ";"));
        return m.appendTail(sb).toString();
    }

    static void loadMappings(Path mcpFile, Path calamusFile, Path featherFile) throws IOException {
        List<String> mcp = Files.readAllLines(mcpFile), cal = Files.readAllLines(calamusFile), fea = Files.readAllLines(featherFile);
        Map<String, String> offToMcp = new HashMap<>(), offToCal = new HashMap<>(), calToFea = new HashMap<>();
        classes(mcp).forEach((off, n) -> offToMcp.put(off, n[2]));
        classes(cal).forEach((off, n) -> offToCal.put(off, n[1]));
        classes(fea).forEach((c, n) -> calToFea.put(c, n[1]));
        Map<String, String> calMember = new HashMap<>(), feaMember = new HashMap<>();
        for (Member m : members(cal)) calMember.put((m.method ? "m " : "f ") + m.owner + "." + m.name + m.desc, m.names[1]);
        for (Member m : members(fea)) feaMember.put((m.method ? "m " : "f ") + m.owner + "." + m.name + m.desc, m.names[1]);

        for (Map.Entry<String, String> e : offToMcp.entrySet()) {
            String calC = offToCal.getOrDefault(e.getKey(), e.getKey());
            CLS.put(e.getValue(), calToFea.getOrDefault(calC, calC));
        }
        for (Member m : members(mcp)) {
            String kind = m.method ? "m " : "f ";
            String calName = calMember.get(kind + m.owner + "." + m.name + m.desc);
            if (calName == null) continue;
            String calC = offToCal.getOrDefault(m.owner, m.owner);
            String feaName = feaMember.getOrDefault(kind + calC + "." + calName + mapDesc(m.desc, offToCal), calName);
            String mcpOwner = offToMcp.getOrDefault(m.owner, m.owner), mcpName = m.names[2];
            if (m.method) {
                String mcpDesc = mapDesc(m.desc, offToMcp);
                METHODS.put(mcpOwner + "." + mcpName + mcpDesc, feaName);
                OVERLOADS.computeIfAbsent(mcpOwner + "." + mcpName, k -> new ArrayList<>()).add(mcpDesc);
            } else {
                FIELDS.put(mcpOwner + "." + mcpName, feaName);
            }
        }
    }

    static Elements elements;
    static Types types;
    static Trees trees;

    static String internal(TypeElement t) { return elements.getBinaryName(t).toString().replace('.', '/'); }

    static boolean game(TypeElement t) { return CLS.containsKey(internal(t)); }

    static String descOf(TypeMirror t) {
        t = types.erasure(t);
        switch (t.getKind()) {
            case BOOLEAN: return "Z"; case BYTE: return "B"; case CHAR: return "C"; case SHORT: return "S";
            case INT: return "I"; case LONG: return "J"; case FLOAT: return "F"; case DOUBLE: return "D"; case VOID: return "V";
            case ARRAY: return "[" + descOf(((ArrayType) t).getComponentType());
            case DECLARED: return "L" + internal((TypeElement) ((DeclaredType) t).asElement()) + ";";
            default: return "Ljava/lang/Object;";
        }
    }

    static String descOf(ExecutableElement e) {
        return e.getParameters().stream().map(p -> descOf(p.asType())).collect(Collectors.joining("", "(", ")")) + descOf(e.getReturnType());
    }

    static String simple(String featherInternal) {
        String s = featherInternal.substring(featherInternal.lastIndexOf('/') + 1);
        return s.substring(s.lastIndexOf('$') + 1);
    }

    static String dotted(String featherInternal) { return featherInternal.replace('/', '.').replace('$', '.'); }

    static boolean annotated(Element e, String simpleName) {
        return e.getAnnotationMirrors().stream().anyMatch(a -> a.getAnnotationType().asElement().getSimpleName().contentEquals(simpleName));
    }

    /** the classes a @Mixin class targets, by internal MCP name */
    static List<String> mixinTargets(TypeElement mixin) {
        List<String> out = new ArrayList<>();
        for (AnnotationMirror a : mixin.getAnnotationMirrors()) {
            if (!a.getAnnotationType().asElement().getSimpleName().contentEquals("Mixin")) continue;
            a.getElementValues().forEach((k, v) -> {
                if (!(v.getValue() instanceof List<?> list)) return;
                for (Object o : list) {
                    Object x = ((AnnotationValue) o).getValue();
                    if (x instanceof TypeMirror tm) out.add(internal((TypeElement) ((DeclaredType) tm).asElement()));
                    else if (x instanceof String s) out.add(s.replace('.', '/'));
                }
            });
        }
        return out;
    }

    static TypeElement mixinOf(Element e) {
        for (Element p = e; p != null; p = p.getEnclosingElement())
            if (p instanceof TypeElement t && annotated(t, "Mixin")) return t;
        return null;
    }

    /** `owner` and every type above it, classes and interfaces, nearest first */
    static List<String> lineage(String owner) {
        List<String> out = new ArrayList<>();
        Deque<String> todo = new ArrayDeque<>(List.of(owner));
        while (!todo.isEmpty()) {
            String o = todo.poll();
            if (out.contains(o)) continue;
            out.add(o);
            TypeElement t = elements.getTypeElement(o.replace('/', '.').replace('$', '.'));
            if (t == null) continue;
            for (TypeMirror s : types.directSupertypes(t.asType()))
                if (s instanceof DeclaredType d) todo.add(internal((TypeElement) d.asElement()));
        }
        return out;
    }

    /** a method in `owner` or the game types above it */
    static String lookupMethod(String owner, String name, String desc) {
        for (String o : lineage(owner)) {
            String hit = METHODS.get(o + "." + name + desc);
            if (hit != null) return hit;
        }
        return null;
    }

    static String lookupField(String owner, String name) {
        for (String o : lineage(owner)) {
            String hit = FIELDS.get(o + "." + name);
            if (hit != null) return hit;
        }
        return null;
    }

    /** every Feather name `name` has as a method of `owner` or above, any descriptor */
    static Set<String> lookupByName(String owner, String name) {
        Set<String> hits = new HashSet<>();
        for (String o : lineage(owner))
            for (String d : OVERLOADS.getOrDefault(o + "." + name, List.of())) hits.add(METHODS.get(o + "." + name + d));
        return hits;
    }

    /** the Feather name for a game element, or one of ours that stands for a game one */
    static String newName(Element e) {
        if (e == null) return null;
        if (e instanceof TypeElement t) return game(t) ? simple(CLS.get(internal(t))) : null;
        if (!(e.getEnclosingElement() instanceof TypeElement owner)) return null;
        if (e instanceof ExecutableElement m) {
            if (m.getKind() != ElementKind.METHOD) return null;
            String name = m.getSimpleName().toString(), desc = descOf(m);
            if (game(owner)) return note(lookupMethod(internal(owner), name, desc), owner, name + desc);
            TypeElement mixin = mixinOf(m);
            if (mixin != null && (annotated(m, "Shadow") || annotated(m, "Overwrite")))
                for (String target : mixinTargets(mixin)) { String hit = lookupMethod(target, name, desc); if (hit != null) return hit; }
            for (ExecutableElement over : overridden(m, owner)) {
                String hit = lookupMethod(internal((TypeElement) over.getEnclosingElement()), name, descOf(over));
                if (hit != null) return hit;
            }
            return null;
        }
        if (e instanceof VariableElement v && v.getKind() == ElementKind.FIELD && !v.getSimpleName().contentEquals("class")) {
            String name = v.getSimpleName().toString();
            if (game(owner)) return note(lookupField(internal(owner), name), owner, name);
            TypeElement mixin = mixinOf(v);
            if (mixin != null && annotated(v, "Shadow"))
                for (String target : mixinTargets(mixin)) { String hit = lookupField(target, name); if (hit != null) return hit; }
        }
        return null;
    }

    static String note(String hit, TypeElement owner, String what) {
        if (hit == null) MISSED.add(internal(owner) + "." + what);
        return hit;
    }

    /** the game methods `m` overrides, nearest first */
    static List<ExecutableElement> overridden(ExecutableElement m, TypeElement owner) {
        List<ExecutableElement> out = new ArrayList<>();
        Deque<TypeMirror> todo = new ArrayDeque<>(types.directSupertypes(owner.asType()));
        Set<String> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            TypeMirror t = todo.poll();
            if (!(t instanceof DeclaredType d) || !(d.asElement() instanceof TypeElement te) || !seen.add(internal(te))) continue;
            if (game(te))
                for (Element x : te.getEnclosedElements())
                    if (x instanceof ExecutableElement c && c.getSimpleName().equals(m.getSimpleName()) && elements.overrides(m, c, owner)) out.add(c);
            todo.addAll(types.directSupertypes(t));
        }
        return out;
    }

    // ---- mixin strings ----

    static final Pattern REF = Pattern.compile("^(L[^;]+;)?([^(:]*)(\\(.*|:.*)?$");

    static String mapClassDesc(String desc) { return mapDesc(desc, CLS); }

    /** `method = "..."`: a method of the mixin's targets */
    static String mapMethodRef(String s, List<String> targets) {
        Matcher m = REF.matcher(s);
        if (!m.matches() || m.group(2).isEmpty() || m.group(2).startsWith("<")) return mapClassDesc(s);
        String owner = m.group(1), name = m.group(2), desc = m.group(3);
        List<String> owners = owner != null ? List.of(owner.substring(1, owner.length() - 1)) : targets;
        Set<String> hits = new HashSet<>();
        for (String o : owners) {
            if (desc != null) { String h = lookupMethod(o, name, desc); if (h != null) hits.add(h); }
            else hits.addAll(lookupByName(o, name));
        }
        if (hits.size() != 1) { if (!hits.isEmpty() || !name.contains("*")) MISSED.add("mixin method " + s + " -> " + hits); return mapClassDesc(s); }
        return (owner != null ? mapClassDesc(owner) : "") + hits.iterator().next() + (desc != null ? mapClassDesc(desc) : "");
    }

    /** `target = "Lowner;name(desc)ret"` or `"Lowner;name:Ltype;"` */
    static String mapTargetRef(String s) {
        Matcher m = REF.matcher(s);
        if (!m.matches() || m.group(1) == null) return mapClassDesc(s);
        String owner = m.group(1).substring(1, m.group(1).length() - 1), name = m.group(2), rest = m.group(3);
        String hit = null;
        if (rest == null || rest.startsWith(":")) hit = lookupField(owner, name);
        else if (!name.startsWith("<")) hit = lookupMethod(owner, name, rest);
        if (hit == null && !name.startsWith("<") && CLS.containsKey(owner)) MISSED.add("mixin target " + s);
        return mapClassDesc(m.group(1)) + (hit != null ? hit : name) + (rest != null ? mapClassDesc(rest) : "");
    }

    // ---- the rewrite ----

    record Edit(long start, long end, String text) {}

    public static void main(String[] args) throws Exception {
        loadMappings(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]));
        String cp = args[3];
        Path src = Path.of(args[4]).toAbsolutePath(), out = Path.of(args[5]).toAbsolutePath();
        List<Path> files;
        try (Stream<Path> s = Files.walk(src)) { files = s.filter(p -> p.toString().endsWith(".java")).sorted().toList(); }

        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        StandardJavaFileManager fm = javac.getStandardFileManager(null, null, null);
        DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
        JavacTask task = (JavacTask) javac.getTask(null, fm, diags,
            List.of("-proc:none", "-classpath", cp, "-Xmaxerrs", "100000", "-nowarn", "-implicit:none"),
            null, fm.getJavaFileObjectsFromPaths(files));
        Iterable<? extends CompilationUnitTree> units = task.parse();
        task.analyze();
        elements = task.getElements(); types = task.getTypes(); trees = Trees.instance(task);
        long errors = diags.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR).peek(d -> System.err.println("javac: " + d)).count();
        System.err.println(errors + " javac errors while reading the sources");

        SourcePositions pos = trees.getSourcePositions();
        for (CompilationUnitTree cu : units) {
            String text = cu.getSourceFile().getCharContent(true).toString();
            TreeMap<Long, Edit> edits = new TreeMap<>();
            new TreePathScanner<Void, Void>() {
                long start(Tree t) { return pos.getStartPosition(cu, t); }
                long end(Tree t) { return pos.getEndPosition(cu, t); }
                void put(long s, long e, String t) { if (s >= 0 && e >= s) edits.putIfAbsent(s, new Edit(s, e, t)); }
                Element el() { return trees.getElement(getCurrentPath()); }

                @Override public Void visitIdentifier(IdentifierTree t, Void v) {
                    String n = newName(el());
                    if (n != null && !n.contentEquals(t.getName())) put(start(t), end(t), n);
                    return null;
                }

                @Override public Void visitMemberSelect(MemberSelectTree t, Void v) {
                    Element e = el();
                    if (e instanceof TypeElement te && game(te) && trees.getElement(new TreePath(getCurrentPath(), t.getExpression())) instanceof PackageElement) {
                        put(start(t), end(t), dotted(CLS.get(internal(te))));
                        return null;
                    }
                    String n = newName(e);
                    if (n != null && !n.contentEquals(t.getIdentifier())) put(end(t) - t.getIdentifier().length(), end(t), n);
                    return super.visitMemberSelect(t, v);
                }

                @Override public Void visitMemberReference(MemberReferenceTree t, Void v) {
                    String n = newName(el());
                    if (n != null && !n.contentEquals(t.getName())) put(end(t) - t.getName().length(), end(t), n);
                    return super.visitMemberReference(t, v);
                }

                @Override public Void visitMethod(MethodTree t, Void v) {
                    String n = newName(el());
                    if (n != null && !n.contentEquals(t.getName())) rename(t, t.getReturnType(), t.getName().toString(), n, "(");
                    return super.visitMethod(t, v);
                }

                @Override public Void visitVariable(VariableTree t, Void v) {
                    String n = newName(el());
                    if (n != null && !n.contentEquals(t.getName())) rename(t, t.getType(), t.getName().toString(), n, "");
                    return super.visitVariable(t, v);
                }

                void rename(Tree decl, Tree typeTree, String old, String n, String follow) {
                    long from = typeTree != null ? end(typeTree) : start(decl);
                    Matcher m = Pattern.compile("\\b" + Pattern.quote(old) + "\\b\\s*" + Pattern.quote(follow)).matcher(text);
                    if (from >= 0 && m.find((int) from)) put(m.start(), m.start() + old.length(), n);
                }

                @Override public Void visitAnnotation(AnnotationTree t, Void v) {
                    TypeElement mixin = mixinOf(trees.getElement(getCurrentPath().getParentPath()) != null
                        ? trees.getElement(getCurrentPath().getParentPath().getParentPath()) : null);
                    String kind = t.getAnnotationType().toString();
                    kind = kind.substring(kind.lastIndexOf('.') + 1);
                    for (ExpressionTree arg : t.getArguments()) {
                        String key = "value";
                        ExpressionTree value = arg;
                        if (arg instanceof AssignmentTree a) { key = a.getVariable().toString(); value = a.getExpression(); }
                        List<ExpressionTree> vals = value instanceof NewArrayTree na && na.getInitializers() != null ? new ArrayList<>(na.getInitializers()) : List.of(value);
                        for (ExpressionTree x : vals) {
                            if (!(x instanceof LiteralTree lit) || !(lit.getValue() instanceof String s)) continue;
                            List<String> targets = mixinTargetsFor(getCurrentPath());
                            String mapped = null;
                            if (key.equals("method")) mapped = mapMethodRef(s, targets);
                            else if (key.equals("target") && kind.equals("At")) mapped = mapTargetRef(s);
                            else if (key.equals("targets") && kind.equals("Mixin")) mapped = dotted(CLS.getOrDefault(s.replace('.', '/'), s.replace('.', '/')));
                            else if (key.equals("value") && (kind.equals("Accessor") || kind.equals("Invoker"))) mapped = accessor(s, kind, targets);
                            if (mapped != null && !mapped.equals(s)) put(start(lit), end(lit), "\"" + mapped + "\"");
                        }
                    }
                    return super.visitAnnotation(t, v);
                }

                List<String> mixinTargetsFor(TreePath p) {
                    for (TreePath q = p; q != null; q = q.getParentPath())
                        if (q.getLeaf() instanceof ClassTree && trees.getElement(q) instanceof TypeElement te && annotated(te, "Mixin")) return mixinTargets(te);
                    return List.of();
                }

                String accessor(String s, String kind, List<String> targets) {
                    for (String t : targets) {
                        Set<String> byName = kind.equals("Accessor") ? Set.of() : lookupByName(t, s);
                        String hit = kind.equals("Accessor") ? lookupField(t, s) : byName.size() == 1 ? byName.iterator().next() : null;
                        if (hit != null) return hit;
                    }
                    MISSED.add("accessor " + s);
                    return null;
                }
            }.scan(cu, null);

            StringBuilder sb = new StringBuilder(text);
            for (Edit e : edits.descendingMap().values()) sb.replace((int) e.start, (int) e.end, e.text);
            Path target = out.resolve(src.relativize(Path.of(cu.getSourceFile().toUri())));
            Files.createDirectories(target.getParent());
            Files.writeString(target, sb);
        }
        MISSED.forEach(m -> System.out.println("unmapped: " + m));
        System.err.println(files.size() + " files, " + MISSED.size() + " unmapped");
    }
}
