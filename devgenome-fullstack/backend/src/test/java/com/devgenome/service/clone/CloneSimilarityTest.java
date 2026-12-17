package com.devgenome.service.clone;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CloneSimilarityTest {

    private static Set<Long> range(long from, long to) {
        Set<Long> s = new HashSet<>();
        for (long i = from; i < to; i++) s.add(i);
        return s;
    }

    @Test
    void smallProjectCopiedIntoABigOneIsStillCaught() {
        Set<Long> copy = range(0, 500);            // 500 fingerprints
        Set<Long> big = range(0, 10_000);          // contains all of them
        assertTrue(CloneDetectionService.similarity(copy, big) >= 99.0);
    }

    @Test
    void unrelatedProjectsScoreZero() {
        assertEquals(0.0, CloneDetectionService.similarity(range(0, 500), range(1000, 2000)));
    }

    @Test
    void tinyRepositoriesFallBackToJaccardSoBoilerplateDoesNotMatch() {
        Set<Long> tiny = range(0, 50);
        Set<Long> big = range(0, 10_000);
        assertTrue(CloneDetectionService.similarity(tiny, big) < 5.0);
    }

    @Test
    void identicalRepositoriesAreHundredPercent() {
        assertEquals(100.0, CloneDetectionService.similarity(range(0, 400), range(0, 400)));
    }
}
