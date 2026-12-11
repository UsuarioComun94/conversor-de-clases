package com.conversor.clases

import java.io.File

fun main(args: Array<String>) {
    var checks = 0
    fun test(raw: String, expected: String, count: Int, recognized: Boolean) {
        val actual = RecognitionText.render(raw)
        check(actual == RecognitionText.Result(expected, count, recognized)) { "$raw -> $actual" }
        check(String(actual.text.toByteArray(Charsets.UTF_8), Charsets.UTF_8) == actual.text)
        checks++
    }
    test("¿Qué tal? Economía y acción.", "¿Qué tal? Economía y acción.", 0, true)
    test("Muy bien. Muy bien.", "Muy bien. Muy bien.", 0, true)
    test("No, no; 3,14 kg y 220 V.", "No, no; 3,14 kg y 220 V.", 0, true)
    test("SI\u0301, a\u0301rbol", "SI\u0301, a\u0301rbol", 0, true)
    test("x < y; x > z", "x < y; x > z", 0, true)
    test("", "", 0, false)
    test(" \n\t", " \n\t", 0, false)
    test("<unk>", "[incierto]", 1, false)
    test("Hola <UNK> mundo", "Hola [incierto] mundo", 1, true)
    test("pre<unk>post", "pre [incierto] post", 1, true)
    test("[unknown] <blank> <blk> <pad> <eps> <s> </s>", "[incierto] [incierto] [incierto] [incierto] [incierto] [incierto] [incierto]", 7, false)
    test("No\uFFFDsí\u0000", "No [incierto] sí [incierto]", 2, true)
    test("<unk>, no <unknown>.", "[incierto], no [incierto].", 2, true)
    test("<tag_nuevo>", "<tag_nuevo>", 0, true)
    test("[incierto]", "[incierto]", 0, true)
    if (args.isNotEmpty()) {
        val raw = File(args.single()).readText(Charsets.UTF_8)
        test(raw, raw, 0, true)
    }
    println("{\"status\":\"HOST_TEXT_POLICY_ONLY\",\"checks_passed\":$checks}")
}
