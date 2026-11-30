package org.polyfrost.polyplus.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.polyplus.client.bedrock.molang.MolangContext
import org.polyfrost.polyplus.client.bedrock.molang.MolangEvaluator
import org.polyfrost.polyplus.client.bedrock.molang.MolangExpr
import org.polyfrost.polyplus.client.bedrock.molang.MolangParser

class MolangCompoundTest {
    private fun eval(script: String, variables: Map<String, Float> = emptyMap()): Pair<Double, MolangContext> {
        val context = MolangContext.forAnimation(0f)
        variables.forEach(context::setVariable)
        return MolangEvaluator.eval(MolangParser.parseExpression(script), context) to context
    }

    @Test
    fun `a compound value runs its statements and is worth its last one`() {
        val (value, context) = eval("({variable.a = 2; variable.b = variable.a + 1;})")
        assertEquals(3.0, value, 1e-6)
        assertEquals(3f, context.getVariable("b"))
    }

    @Test
    fun `a return gives a compound value its worth and ends it`() {
        val (value, context) = eval("({variable.a = 2; return variable.a * 10; variable.a = 5;})")
        assertEquals(20.0, value, 1e-6)
        assertEquals(2f, context.getVariable("a"))
    }

    @Test
    fun `a compound value nests inside a condition`() {
        val (skipped, whenFalse) = eval("({((variable.x>0)?({({variable.t=7;});}):0.0);})")
        assertEquals(0.0, skipped, 1e-6)
        assertEquals(0f, whenFalse.getVariable("t"))

        val (taken, whenTrue) = eval("({((variable.x>0)?({({variable.t=7;});}):0.0);})", mapOf("x" to 1f))
        assertEquals(7.0, taken, 1e-6)
        assertEquals(7f, whenTrue.getVariable("t"))
    }

    @Test
    fun `the catalog's compound values read`() {
        val (roll, context) = eval("({({variable.random_rot=math.random(0.0,360.0)});})")
        assertTrue(roll in 0.0..360.0)
        assertTrue(context.getVariable("random_rot") in 0f..360f)

        // spider_crawl's arm swing, as its file has it: nothing is moving here, so it comes to 0
        val (crawl, _) = eval(
            "({((query.modified_distance_moved>variable.last_modified_distance_moved)?({({variable.last_moved_time=query.anim_time});}):0.0);" +
                "({variable.last_modified_distance_moved=query.modified_distance_moved});" +
                "({return ((math.sin((query.modified_distance_moved*20.0))*45.0)*math.clamp((1.0-(query.anim_time-variable.last_moved_time)),0.0,1.0))});})",
        )
        assertEquals(0.0, crawl, 1e-6)
    }

    @Test
    fun `a script splits on the semicolons that separate its statements`() {
        val statements = MolangParser.parseStatements("variable.a = 1; {variable.b = 2; return variable.b;}; variable.c = 3;")
        assertEquals(3, statements.size)
        assertEquals("variable.c", statements[2].target?.let { "${it.root}.${it.path.last()}" })
        val middle = statements[1].expression as MolangExpr.Block
        assertEquals(2, middle.statements.size)
        assertTrue(middle.statements[1].returns)
    }

    @Test
    fun `a script in braces is read without them`() {
        val statements = MolangParser.parseStatementBlock("{variable.a = 1; variable.b = variable.a + 1;}")
        assertEquals(2, statements.size)
        assertEquals("variable.b", statements[1].target?.let { "${it.root}.${it.path.last()}" })
    }

    @Test
    fun `a return ends a script`() {
        val context = MolangContext.forAnimation(0f)
        MolangEvaluator.execute(
            MolangParser.parseStatements("variable.a = 1; return 0.0; variable.b = 2;"),
            context,
        )
        assertEquals(1f, context.getVariable("a"))
        assertEquals(0f, context.getVariable("b"))
    }

    @Test
    fun `the further math functions work in degrees`() {
        assertEquals(3.0, eval("math.round(2.6)").first, 1e-6)
        assertEquals(-2.0, eval("math.trunc(-2.7)").first, 1e-6)
        assertEquals(90.0, eval("math.atan2(1.0, 0.0)").first, 1e-4)
        assertEquals(30.0, eval("math.asin(0.5)").first, 1e-4)
        assertEquals(1.0, eval("math.cos(0.0)").first, 1e-6)
    }
}
