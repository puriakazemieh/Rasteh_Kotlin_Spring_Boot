package com.kazemieh.rasteh.rfq.domain

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class RfqDomainTest {
    @Test
    fun `enforces RFQ state transitions and blocks self-quoting`() {
        assertThat(RfqStateMachine.canTransition(RfqStatus.OPEN, RfqStatus.QUOTED)).isTrue()
        assertThat(RfqStateMachine.canTransition(RfqStatus.QUOTED, RfqStatus.ACCEPTED)).isTrue()
        assertThat(RfqStateMachine.canTransition(RfqStatus.ACCEPTED, RfqStatus.CANCELLED)).isFalse()

        assertThatThrownBy { RfqStateMachine.requireNotSelfQuote(7L, 7L) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("own RFQ")
    }
}
