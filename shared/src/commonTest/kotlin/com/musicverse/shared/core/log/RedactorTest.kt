package com.musicverse.shared.core.log

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RedactorTest {
    // Kunci sintetis berformat Google API key. Jangan pernah menaruh kunci asli di tes.
    private val fakeGoogleKey = "AIza" + "A".repeat(35)

    private val samples =
        listOf(
            "GET https://music.example/v1/search?key=$fakeGoogleKey&prettyPrint=false failed",
            "stream https://rr1.example/videoplayback?expire=1&sig=abc#frag ok.",
            "https://user:pw@host.example/path?x",
            "https://host.example/plain/path",
            "Authorization: Bearer abcdef123456",
            "X-Goog-Api-Key: $fakeGoogleKey",
            "{\"access_token\":\"BQDabc123\",\"name\":\"ok\"}",
            "token=abc123&other=1",
            "jwt eyJhbGciOi.eyJzdWIiOjE.sigPart_-x end",
            "a Bearer abcdefghij tail",
            "no secrets here: key concepts",
        )

    @Test
    fun urlQueryValuesAreRedactedButNamesKept() {
        assertEquals(
            "GET https://music.example/v1/search?key=[REDACTED]&prettyPrint=[REDACTED] failed",
            Redactor.redact(samples[0]),
        )
    }

    @Test
    fun urlFragmentAndSignedParamsAreRedacted() {
        assertEquals(
            "stream https://rr1.example/videoplayback?expire=[REDACTED]&sig=[REDACTED]#[REDACTED] ok.",
            Redactor.redact(samples[1]),
        )
    }

    @Test
    fun urlUserInfoAndBareQueryAreRedacted() {
        assertEquals("https://[REDACTED]@host.example/path?[REDACTED]", Redactor.redact(samples[2]))
    }

    @Test
    fun plainUrlIsUntouched() {
        assertEquals(samples[3], Redactor.redact(samples[3]))
    }

    @Test
    fun authorizationHeaderIsRedacted() {
        assertEquals("Authorization: [REDACTED]", Redactor.redact(samples[4]))
    }

    @Test
    fun googleApiKeyIsRedactedEverywhere() {
        assertEquals("X-Goog-Api-Key: [REDACTED]", Redactor.redact(samples[5]))
        assertEquals("using [REDACTED] now", Redactor.redact("using $fakeGoogleKey now"))
    }

    @Test
    fun namedSecretsInJsonAndPairsAreRedacted() {
        assertEquals("{\"access_token\":[REDACTED],\"name\":\"ok\"}", Redactor.redact(samples[6]))
        assertEquals("token=[REDACTED]&other=1", Redactor.redact(samples[7]))
    }

    @Test
    fun jwtAndBearerInProseAreRedacted() {
        assertEquals("jwt [REDACTED] end", Redactor.redact(samples[8]))
        assertEquals("a Bearer [REDACTED] tail", Redactor.redact(samples[9]))
    }

    @Test
    fun innocuousTextIsUntouched() {
        assertEquals(samples[10], Redactor.redact(samples[10]))
    }

    @Test
    fun redactionIsIdempotent() {
        for (sample in samples) {
            val once = Redactor.redact(sample)
            assertEquals(once, Redactor.redact(once), "not idempotent for: $sample")
        }
    }

    @Test
    fun noSampleLeaksTheFakeKey() {
        for (sample in samples) {
            assertFalse(Redactor.redact(sample).contains(fakeGoogleKey), "leak in: $sample")
        }
    }
}
