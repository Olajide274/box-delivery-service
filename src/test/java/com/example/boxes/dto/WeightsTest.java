package com.example.boxes.dto;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class WeightsTest {

    @Test
    void showsWeightsInTheirShortestFormWithoutScientificNotation() {
        assertThat(Weights.plain(new BigDecimal("500.00")).toString()).isEqualTo("500");
        assertThat(Weights.plain(new BigDecimal("500")).toString()).isEqualTo("500");
        assertThat(Weights.plain(new BigDecimal("350.50")).toString()).isEqualTo("350.5");
        assertThat(Weights.plain(new BigDecimal("12.25")).toString()).isEqualTo("12.25");
        assertThat(Weights.plain(null)).isNull();
    }

    @Test
    void stripTrailingZerosAloneWouldProduceScientificNotation() {
        // This is the Java trap that Weights.plain avoids.
        assertThat(new BigDecimal("500").stripTrailingZeros().toString()).isEqualTo("5E+2");
    }

    @Test
    void equalsAndCompareToTreatTheSameWeightDifferently() {
        BigDecimal a = new BigDecimal("500");
        BigDecimal b = new BigDecimal("500.00");
        assertThat(a.equals(b)).isFalse();     // different scale
        assertThat(a.compareTo(b)).isZero();   // same value: this is what the service uses
    }
}
