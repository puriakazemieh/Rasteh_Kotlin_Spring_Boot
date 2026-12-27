package com.kazemieh.rasteh.search.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * Golden corpus regression tests for Persian/Arabic/Latin search normalization
 * covering Lalehzar electrical pilot queries.
 */
class PersianSearchGoldenCorpusTest {
    private val cases = listOf(
        "كابلِ برق" to "کابل برق",
        "سيم افشان ۲.۵" to "سیم افشان 2.5",
        "لامپ\u200Cال\u200Cای\u200Cدی" to "لامپ ال ای دی",
        "كليد و پريز" to "کلید و پریز",
        "فيوز مينيـاتوري" to "فیوز مینیاتوری",
        "محافظ ولتاژ ١٦ آمپر" to "محافظ ولتاژ 16 امپر",
        "آداپتور ۱۲ ولت LED" to "اداپتور 12 ولت led",
        "پروژكتور ۵۰ وات" to "پروژکتور 50 وات",
        "ترمينال ريلي" to "ترمینال ریلی",
        "داكت پلاستيكي" to "داکت پلاستیکی",
        "سنسور حركتي سقفي" to "سنسور حرکتی سقفی",
        "آيفون تصويري" to "ایفون تصویری",
    )

    @Test
    fun `matches every golden normalization case`() {
        cases.forEach { (raw, expected) ->
            assertThat(PersianTextNormalizer.normalize(raw))
                .describedAs("normalize(%s)", raw)
                .isEqualTo(expected)
        }
    }
}
