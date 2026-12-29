package io.github.erkko68.koto

import io.github.erkko68.koto.interop.interopScope
import kotlin.io.encoding.Base64
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val RATE = 48000
private const val FRAMES = RATE / 2

/** Ogg Vorbis, which miniaudio decodes with stb_vorbis (c/koto/manual/KotoImplementation.c). */
class VorbisTest {
    /** [block] with a decoder of [SWEEP]'s own copy, and what reads its next frames, as mono f32. */
    private fun decode(block: (Decoder, (Int) -> FloatArray) -> Unit) = DecoderConfig.init(Format.F32, 1, RATE).use {
        Decoder.initMemory(SWEEP, it)
    }.use { decoder ->
        block(decoder) { frames ->
            FloatArray(frames).also { out ->
                interopScope {
                    val pointer = toInterop(out)
                    assertEquals(frames.toLong(), dataSourceReadPcmFrames(decoder.decoderHandle, pointer, frames.toLong()))
                    pointer.fromInterop(out)
                }
            }
        }
    }

    @Test
    fun itDecodesToTheToneThatWasEncoded() = decode { decoder, read ->
        assertEquals(FRAMES.toLong(), dataSourceGetLengthInPcmFrames(decoder.decoderHandle))
        val out = read(FRAMES)
        val off = sqrt(out.indices.sumOf { val d = out[it] - sweep(it); d * d } / FRAMES)
        assertTrue(off < 0.02, "off by $off")
    }

    @Test
    fun itLoopsBetweenTwoPointsToTheFrame() = decode { decoder, read ->
        dataSourceSetLoopPointInPcmFrames(decoder.decoderHandle, 7000, 19000)
        dataSourceSetLooping(decoder.decoderHandle, true)
        val once = read(19000)
        // Twice round, in pieces as an engine reads it: miniaudio ends a single read at the second loop end it meets.
        val again = List(50) { read(480).asList() }.flatten()
        val off = again.indices.maxOf { abs(again[it] - once[7000 + it % 12000]) }
        assertTrue(off < 0.001f, "off by $off")
    }

    @Test
    fun aSoundPlaysTheBytesRegisteredUnderItsName() = EngineConfig.init().use { config ->
        config.noDevice = true
        config.channels = 1
        config.sampleRate = RATE
        Engine.init(config)
    }.use { engine ->
        engine.resourceManager!!.registerEncodedData("sweep.ogg", SWEEP)
        Sound.initFromFile(engine, "sweep.ogg", 0, null, null).use { sound ->
            sound.setSpatializationEnabled(false)
            sound.start()
            val out = FloatArray(4800)
            interopScope {
                val pointer = toInterop(out)
                engine.readPcmFrames(pointer, 4800)
                pointer.fromInterop(out)
            }
            assertTrue(sqrt(out.sumOf { (it * it).toDouble() } / 4800) > 0.1, "silent")
        }
    }
}

/** Half a second of a sine rising from 220 to 880 Hz: no part of it sounds like another. */
private fun sweep(frame: Int): Double {
    val t = frame.toDouble() / RATE
    return 16000 / 32768.0 * sin(2 * PI * (220 * t + 660 * t * t))
}

/** [sweep] as an Ogg Vorbis file, mono at 48 kHz. */
private val SWEEP = Base64.decode(
    "T2dnUwACAAAAAAAAAADeskiYAAAAAMwNbCMBHgF2b3JiaXMAAAAAAYC7AAD/////gLsAAP////+4AU9nZ1MAAAAAAAAAAAAA3rJImAEAAADFqtDu" +
    "Dzb/////////////////MgN2b3JiaXMNAAAATGF2ZjYyLjEyLjEwMAEAAAAVAAAAZW5jb2Rlcj1MYXZmNjIuMTIuMTAwAQV2b3JiaXMfQkNWAQAA" +
    "AQAYY1QpRplS0kqJGXOUMUaZYpJKiaWEFkJInXMUU6k515xrrLm1IIQQGlNQKQWZUo5SaRljkCkFmVIQS0kldBI6J51jEFtJwdaYa4tBthyEDZpS" +
    "TCnElFKKQggZU4wpxZRSSkIHJXQOOuYcU45KKEG4nHOrtZaWY4updJJK5yRkTEJIKYWSSgelU05CSDWW1lIpHXNSUmpB6CCEEEK2IIQNgtCQVQAA" +
    "AQDAQBAasgoAUAAAEIqhGIoChIasAgAyAAAEoCiO4iiOIzmSY0kWEBqyCgAAAgAQAADAcBRJkRTJsSRL0ixL00RRVX3VNlVV9nVd13Vd13UgNGQV" +
    "AAABAEBIp5mlGiDCDGQYCA1ZBQAgAAAARijCEANCQ1YBAAABAABiKDmIJrTmfHOOg2Y5aCrF5nRwItXmSW4q5uacc845J5tzxjjnnHOKcmYxaCa0" +
    "5pxzEoNmKWgmtOacc57E5kFrqrTmnHPGOaeDcUYY55xzmrTmQWo21uaccxa0pjlqLsXmnHMi5eZJbS7V5pxzzjnnnHPOOeecc6oXp3NwTjjnnHOi" +
    "9uZabkIX55xzPhmne3NCOOecc84555xzzjnnnHOC0JBVAAAQAABBGDaGcacgSJ+jgRhFiGnIpAfdo8MkaAxyCqlHo6ORUuoglFTGSSmdIDRkFQAA" +
    "CAAAIYQUUkghhRRSSCGFFFKIIYYYYsgpp5yCCiqppKKKMsoss8wyyyyzzDLrsLPOOuwwxBBDDK20EktNtdVYY62555xrDtJaaa211koppZRSSikI" +
    "DVkFAIAAABAIGWSQQUYhhRRSiCGmnHLKKaigAkJDVgEAgAAAAgAAADzJc0RHdERHdERHdERHdETHczxHlERJlERJtEzL1ExPFVXVlV1b1mXd9m1h" +
    "F3bd93Xf93Xj14VhWZZlWZZlWZZlWZZlWZZlWYLQkFUAAAgAAIAQQgghhRRSSCGlGGPMMeegk1BCIDRkFQAACAAgAAAAwFEcxXEkR3IkyZIsSZM0" +
    "S7M8zdM8TfREURRN01RFV3RF3bRF2ZRN13RN2XRVWbVdWbZt2dZtX5Zt3/d93/d93/d93/d93/d1HQgNWQUASAAA6EiOpEiKpEiO4ziSJAGhIasA" +
    "ABkAAAEAKIqjOI7jSJIkSZakSZ7lWaJmaqZneqqoAqEhqwAAQAAAAQAAAAAAKJriKabiKaLiOaIjSqJlWqKmaq4om7Lruq7ruq7ruq7ruq7ruq7r" +
    "uq7ruq7ruq7ruq7ruq7ruq7rui4QGrIKAJAAANCRHMmRHEmRFEmRHMkBQkNWAQAyAAACAHAMx5AUybEsS9M8zdM8TfRET/RMTxVd0QVCQ1YBAIAA" +
    "AAIAAAAAADAkw1IsR3M0SZRUS7VUTbVUSxVVT1VVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVTVN0zRNIDRkJQAABADAYo3B5SAhJSXl" +
    "3hDCEJOeMSYhtV4hBJGS3jEGFYOeMqIMct5C4xCDHggNWREARAEAAMYgxxBzyDlHqZMSOeeodJQa5xyljlJnKcWYYs0oldhSrI1zjlJHraOUYiwt" +
    "dpRSjanGAgAAAhwAAAIshEJDVgQAUQAAhDFIKaQUYow5p5xDjCnnmHOGMeYcc44556B0UirnnHROSsQYc445p5xzUjonlXNOSiehAACAAAcAgAAL" +
    "odCQFQFAnACAQZI8T/I0UZQ0TxRFU3RdUTRd1/I81fRMU1U90VRVU1Vt2VRVWZY8zzQ901RVzzRV1VRVWTZVVZZFVdVt03V123RV3ZZt2/ddWxZ2" +
    "UVVt3VRd2zdV1/Zd2fZ9WdZ1Y/I8VfVM03U903Rl1XVtW3VdXfdMU5ZN15Vl03Vt25VlXXdl2fc103Rd01Vl2XRd2XZlV7ddWfZ903WF35VlX1dl" +
    "WRh2XfeFW9eV5XRd3VdlVzdWWfZ9W9eF4dZ1YZk8T1U903RdzzRdV3VdX1dd19Y105Rl03Vt2VRdWXZl2fddV9Z1zzRl2XRd2zZdV5ZdWfZ9V5Z1" +
    "3XRdX1dlWfhVV/Z1WdeV4dZt4Tdd1/dVWfaFV5Z14dZ1Ybl1XRg+VfV9U3aF4XRl39eF31luXTiW0XV9YZVt4VhlWTl+4ViW3feVZXRdX1ht2RhW" +
    "WRaGX/id5fZ943h1XRlu3efMuu8Mx++k+8rT1W1jmX3dWWZfd47hGDq/8OOpqq+brisMpywLv+3rxrP7vrKMruv7qiwLvyrbwrHrvvP8vrAso+z6" +
    "wmrLwrDatjHcvm4sv3Acy2vryjHrvlG2dXxfeArD83R1XXlmXcf2dXTjRzh+ygAAgAEHAIAAE8pAoSErAoA4AQCPJImiZFmiKFmWKIqm6LqiaLqu" +
    "pGmmqWmeaVqaZ5qmaaqyKZquLGmaaVqeZpqap5mmaJqua5qmrIqmKcumasqyaZqy7LqybbuubNuiacqyaZqybJqmLLuyq9uu7Oq6pFmmqXmeaWqe" +
    "Z5qmasqyaZquq3meanqeaKqeKKqqaqqqraqqLFueZ5qa6KmmJ4qqaqqmrZqqKsumqtqyaaq2bKqqbbuq7Pqybeu6aaqybaqmLZuqatuu7OqyLNu6" +
    "L2maaWqeZ5qa55mmaZqybJqqK1uep5qeKKqq5ommaqqqLJumqsqW55mqJ4qq6omea5qqKsumatqqaZq2bKqqLZumKsuubfu+68qybqqqbJuqauum" +
    "asqybMu+78qq7oqmKcumqtqyaaqyLduy78uyrPuiacqyaaqybaqqLsuybRuzbPu6aJqybaqmLZuqKtuyLfu6LNu678qub6uqrOuyLfu67vqucOu6" +
    "MLyybPuqrPq6K9u6b+sy2/Z9RNOUZVM1bdtUVVl2Zdn2Zdv2fdE0bVtVVVs2TdW2ZVn2fVm2bWE0Tdk2VVXWTdW0bVmWbWG2ZeF2Zdm3ZVv2ddeV" +
    "dV/XfePXZd3murLty7Kt+6qr+rbu+8Jw667wCgAAGHAAAAgwoQwUGrISAIgCAACMYYwxCI1SzjkHoVHKOecgZM5BCCGVzDkIIZSSOQehlJQy5yCU" +
    "klIIoZSUWgshlJRSawUAABQ4AAAE2KApsThAoSErAYBUAACD41iW55miatqyY0meJ4qqqaq27UiW54miaaqqbVueJ4qmqaqu6+ua54miaaqq6+q6" +
    "aJqmqaqu67q6Lpqiqaqq67qyrpumqqquK7uy7Oumqqqq68quLPvCqrquK8uybevCsKqu68qybNu2b9y6ruu+7/vCka3rui78wjEMRwEA4AkOAEAF" +
    "NqyOcFI0FlhoyEoAIAMAgDAGIYMQQgYhhJBSSiGllBIAADDgAAAQYEIZKDRkRQAQJwAAGEMppJRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkgp" +
    "pZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkqppJRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJK" +
    "KaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRS" +
    "SimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWU" +
    "UkoppZRSSimllFJKKaWUUkoplVJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWUUkoppZRSSimllFJKKaWU" +
    "UkoppZRSSimllFJKKaWUUkoppZRSCgCQinAAkHowoQwUGrISAEgFAACMUUopxpyDEDHmGGPQSSgpYsw5xhyUklLlHIQQUmktt8o5CCGk1FJtmXNS" +
    "Wosx5hgz56SkFFvNOYdSUoux5ppr7qS0VmuuNedaWqs115xzzbm0FmuuOdecc8sx15xzzjnnGHPOOeecc84FAOA0OACAHtiwOsJJ0VhgoSErAYBU" +
    "AAACGaUYc8456BBSjDnnHIQQIoUYc845CCFUjDnnHHQQQqgYc8w5CCGEkDnnHIQQQgghcw466CCEEEIHHYQQQgihlM5BCCGEEEooIYQQQgghhBA6" +
    "CCGEEEIIIYQQQgghhFJKCCGEEEIJoZRQAABggQMAQIANqyOcFI0FFhqyEgAAAgCAHJagUs6EQY5Bjw1BylEzDUJMOdGZYk5qMxVTkDkQnXQSGWpB" +
    "2V4yCwAAgCAAIMAEEBggKPhCCIgxAABBiMwQCYVVsMCgDBoc5gHAA0SERACQmKBIu7iALgNc0MVdB0IIQhCCWBxAAQk4OOGGJ97whBucoFNU6iAA" +
    "AAAAAAoA4AEA4KAAIiKaq7C4wMjQ2ODo8AgAAAAAABUA+AAAOD6AiIjmKiwuMDI0Njg6PAIAAAAAAAAAAICAgAAAAAAAQAAAAICAT2dnUwAEwF0A" +
    "AAAAAADeskiYAgAAAAvYd2sZFSkhIyIiIiUkJCUlIyEiJSQlJygkJSQmSIT76v38BwgAh4Cru3yvHF28MDYpAfpb/9ILIvbdQ3X7WqgpnhQAAAAA" +
    "AAAA6EcFANhTz7acDN/a2tramiQJvlvfdLngvu8eeHtDTfGkAAAAAAAAAIC+DwCAG/56DAAAvkv/ixLdxO4DundkQ03xpAAAAAAAAAAAV2MAAId7" +
    "GpoBAAC+W3+jk79/u0+k/I2Qrqa4GvRfVRsAAAAAAAAAgKqQDQAAXlu/kacAGN/uF3ingpriSQEAAAAAAAAA2AEA0H7aHgkAAF5bv/JbAbi+3e/g" +
    "DTXFkwIAAAAAAAAA8NwAAODS/ykjAAB+W7/yVwG1Bne/Ydd3MrWmeFIAAAAAAAAAALw5AADAvW/4JQEAXks/rbuA6qTdglbfUZqupnhSAAAAAAAA" +
    "AAD0FgAASOa/WgEAXlvf1YeAyuRdRcnfKMbRaoqrAR7+WbUAAAAAAAAAAAh8yRMAfls/1IcA2p/dRPTO9kjWFE8KAAAAAAAAAAD9kwCAChWFKycV" +
    "AH5bP5W7AELb/cF850p5a4onBQAAAAAAAAAADgAA0UWnl6eVAABeWz/shwDKvoejeuYAaoonBQAAAAAAAAAADgEAUGHPv64EAF5LP4OHAMbcI9F7" +
    "FkJNcTUA/fn3BAAAAAAAAAAAqo63AF5b39WnAKJzj0TnXYSa4kkBAAAAAAAAAADPBAAA3FR9SQB+W1/JpwAqdA8ueL6rUVM8KQAAAAAAAAAAYHgA" +
    "AMBFF6uwRVkBfltfwVMAMbr7f+F+n49RUzwpAAAAAAAAAADAewIAEArfAmMAXltf2FMAGnz394H73edDTfEYADx/4AIAAAAAAAAAgHKo/dgTAF5L" +
    "P/xDQOka7t6/Fw/vbwU1xZMBAAAAAAAAAAD6HgAAgNrvTw4BAF5bP8a74A/i2z+WPHy/JGqKDwDspSsBAAAAAAAAAAAAAEB4rQUAAAB+Wz/2h+AH" +
    "Xvsz0t3vHWqKpb8RAAAAAAAAAABzAQAAAGji3wR+W98vD8EPbOyPkfp8Q03x6FWtAAAAAAAAAACMlQEAAABAr/0CXltfz4fgO2juz8iy3/jVFCEh" +
    "AQAAAAAAAPABAACfvFmvAAAAXktfL0/Bb3DfH4Fuv4mwmiIsf/h1AAAAAAAAAAC13wgAAAB7wQB++p7KU/ADWefdqPdXOF9N8UGM03k6A/s0AAAY" +
    "FQAAQPabnzmc+Nlcvk6NhQIALEAHXAAX3adH0X16FN2nW30BTQENQAESkAA=",
)
