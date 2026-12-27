package com.kazemieh.rasteh.search.domain

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PersianTextNormalizerTest {
    @Test
    fun `normalizes arabic letters digits zwnj and diacritics`() {
        val raw = "  كابلِ  بَرقِ  مسي\u200C ۱۲۳ ٤٥٦  "
        assertThat(PersianTextNormalizer.normalize(raw)).isEqualTo("کابل برق مسی 123 456")
    }

    @Test
    fun `normalizes blank input to empty string`() {
        assertThat(PersianTextNormalizer.normalize("   \u200C  ")).isEmpty()
        assertThat(PersianTextNormalizer.normalize(null)).isEmpty()
    }

    @Test
    fun `tokenizes distinct normalized terms`() {
        assertThat(PersianTextNormalizer.tokenize("لامپ LED لامپ led"))
            .containsExactly("لامپ", "led")
    }
}
