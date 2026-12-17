package com.devgenome.service.git;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProvenanceServiceTest {

    private static JGitService.CommitData commit(String name, String email, int added) {
        return new JGitService.CommitData("h" + Math.random(), name, email, "msg", Instant.now(), added, 0);
    }

    private static List<JGitService.CommitData> many(String name, String email, int n, int linesEach) {
        List<JGitService.CommitData> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(commit(name, email, linesEach));
        return out;
    }

    @Test
    void ownersOwnCommitsAreNotFlagged() {
        var r = ProvenanceService.analyze("varsha/shop", many("Varsha K", "123+varsha@users.noreply.github.com", 12, 40),
                false, null, 0);
        assertFalse(r.flagged());
        assertTrue(r.notes().isEmpty());
    }

    @Test
    void ownerWithNoCommitsAmongSeveralOtherAuthorsIsFlaggedOnItsOwn() {
        List<JGitService.CommitData> commits = new ArrayList<>();
        commits.addAll(many("Alice Chen", "alice@corp.com", 8, 30));
        commits.addAll(many("Bob Rao", "bob@corp.com", 6, 30));
        var r = ProvenanceService.analyze("varsha/shop", commits, false, null, 0);
        assertTrue(r.authorshipMismatch());
        assertTrue(r.flagged());
    }

    @Test
    void ownerWithAFewCommitsIsNotedButNeedsASecondSignal() {
        List<JGitService.CommitData> commits = new ArrayList<>();
        commits.addAll(many("Alice Chen", "alice@corp.com", 8, 30));
        commits.addAll(many("Bob Rao", "bob@corp.com", 6, 30));
        commits.addAll(many("Varsha", "v@x.com", 1, 30));
        var r = ProvenanceService.analyze("varsha/shop", commits, false, null, 0);
        assertTrue(r.authorshipMismatch());
        assertFalse(r.flagged());
        assertTrue(ProvenanceService.analyze("varsha/shop", commits, true, "corp/shop", 0).flagged());
    }

    @Test
    void authorshipMismatchPlusForkIsFlagged() {
        List<JGitService.CommitData> commits = new ArrayList<>();
        commits.addAll(many("Alice Chen", "alice@corp.com", 8, 30));
        commits.addAll(many("Bob Rao", "bob@corp.com", 6, 30));
        var r = ProvenanceService.analyze("varsha/shop", commits, true, "corp/shop", 0);
        assertTrue(r.flagged());
        assertTrue(r.notes().get(0).contains("corp/shop"));
    }

    @Test
    void oneAuthorUnderADifferentNameIsOnlyANote() {
        var r = ProvenanceService.analyze("varsha-k99", many("Priya Nair", "p@x.com", 10, 20), false, null, 0);
        assertFalse(r.authorshipMismatch());
        assertFalse(r.flagged());
        assertEquals(1, r.notes().size());
    }

    @Test
    void wholeProjectInTheFirstCommitIsDetected() {
        List<JGitService.CommitData> commits = new ArrayList<>();
        commits.add(commit("Varsha", "v@x.com", 5000));
        commits.addAll(many("Varsha", "v@x.com", 5, 20));
        var r = ProvenanceService.analyze("varsha/app", commits, false, null, 0);
        assertTrue(r.bulkImport());
        assertTrue(r.flagged());
    }

    @Test
    void singleLargeUploadIsFlaggedButASmallOneIsNot() {
        assertTrue(ProvenanceService.analyze("varsha/app", many("Varsha", "v@x.com", 1, 3000), false, null, 0).flagged());
        assertFalse(ProvenanceService.analyze("varsha/app", many("Varsha", "v@x.com", 1, 200), false, null, 0).flagged());
    }

    @Test
    void botsAreIgnoredWhenCountingAuthors() {
        List<JGitService.CommitData> commits = new ArrayList<>(many("Varsha", "v@x.com", 6, 20));
        commits.addAll(many("dependabot[bot]", "bot@github.com", 20, 5));
        var r = ProvenanceService.analyze("varsha/app", commits, false, null, 0);
        assertFalse(r.authorshipMismatch());
    }

    @Test
    void ownerMatchingHandlesCommonIdentityShapes() {
        assertTrue(ProvenanceService.matchesOwner("varsha", null, "Varsha"));
        assertTrue(ProvenanceService.matchesOwner("Someone", "99+varsha@users.noreply.github.com", "varsha"));
        assertTrue(ProvenanceService.matchesOwner("Varsha K", "x@y.com", "varsha-k-dev"));
        assertFalse(ProvenanceService.matchesOwner("Alice Chen", "alice@corp.com", "varsha"));
    }
}
