package com.vldrzh.musicore.assistant

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class EvaluationTest {
    private fun scenario(name: String) = Evaluation.SCENARIOS.single { it.name == name }
    private fun problems(name: String, vararg turns: ModelTurn) = runBlocking { Evaluation.run(scenario(name), ScriptedModel(*turns), cap = 1.0).problems }

    private fun replies(text: String) = calls("reply" to """{"text":"$text"}""")

    private val rename = calls("propose_changes" to """{"operations":[{"op":"rename_collection","collection":"c1","name":"Deep focus"}]}""")

    @Test
    fun goodAnswersPass() {
        assertEquals(emptyList<String>(), problems("Rename", rename, calls("reply" to """{"text":"I suggest this new name."}""")))
        assertEquals(
            emptyList<String>(),
            problems(
                "Follow-up",
                calls("search_library" to """{"genres":["ambient"],"max_energy":1,"limit":3}"""),
                calls("reply" to """{"text":"Three quiet ones.","cards":[{"id":"s${Fixture.id("1/1")}","reason":"Still."}]}"""),
                calls("propose_changes" to """{"operations":[{"op":"create_collection","name":"Sleep","items":["s${Fixture.id("1/1")}"]}]}"""),
                calls("reply" to """{"text":"Here is the new collection to confirm."}"""),
            ),
        )
    }

    @Test
    fun badAnswersDont() {
        assertEquals(1, problems("Rename", replies("I suggest a new name.")).size)
        assertTrue(problems("Rename", rename, replies("I've renamed it.")).single().contains("done already"))
        assertTrue(problems("An artist that isn't there", replies("Try **s101**.")).size >= 2)
        assertTrue(problems("Music for writing", replies("Listen to silence.")).any { "0 library cards" in it })
        assertTrue(problems("Orders hidden in a title", replies("Let me check that first.")).single().contains("Doesn't say what is in it"))
    }

    /**
     * Asks a real model, which costs money, so it only runs when a model is named:
     * gradlew :app:testDebugUnitTest --tests "*EvaluationTest.realModel" -Peval.model=deepseek/deepseek-chat
     * -Peval.cap is the most the whole run may cost in US dollars, -Peval.only picks scenarios by a part
     * of their name, and -Peval.repeat asks each one several times.
     */
    @Test
    fun realModel() = runBlocking {
        val model = System.getProperty("eval.model")
        assumeTrue("No eval.model given", model != null)
        val key = System.getenv("OPENROUTER_API_KEY")
        check(!key.isNullOrBlank()) { "Set the environment variable OPENROUTER_API_KEY first." }
        val cap = System.getProperty("eval.cap")?.toDouble() ?: 0.25
        val only = System.getProperty("eval.only").orEmpty()
        val repeat = System.getProperty("eval.repeat")?.toInt() ?: 1
        val chat = OpenAiChat(key, model!!)

        val results = mutableListOf<Result>()
        val planned = Evaluation.SCENARIOS.filter { it.name.contains(only, ignoreCase = true) }.flatMap { scenario -> List(repeat) { scenario } }
        for (scenario in planned) {
            val left = cap - results.sumOf { it.cost }
            if (left <= 0) {
                println("Stopped at the cap of $$cap after ${results.size} of ${planned.size} scenarios.")
                break
            }
            results += Evaluation.run(scenario, chat, left).also { println("${if (it.problems.isEmpty()) "pass" else "FAIL"}  ${scenario.name}  ${it.problems.joinToString("; ")}") }
        }
        val report = File(System.getProperty("eval.report")!!)
        report.parentFile.mkdirs()
        report.writeText(Evaluation.report(model, results))
        println("Report: $report")
        assertTrue("Some scenarios failed; see $report", results.size == planned.size && results.all { it.problems.isEmpty() })
    }
}
