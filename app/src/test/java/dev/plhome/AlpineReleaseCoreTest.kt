package dev.plhome

import org.junit.Assert.*
import org.junit.Test

class AlpineReleaseCoreTest {
    @Test fun olderReleasesAreDetected() {
        assertTrue(AlpineReleaseCore.isOlder("3.24.2", "3.25.0"))
        assertTrue(AlpineReleaseCore.isOlder("3.24.9", "3.25.0"))
        assertTrue(AlpineReleaseCore.isOlder("3.9.0", "3.10.0"))
        assertTrue(AlpineReleaseCore.isOlder("3.25.0", "3.25.1"))
    }

    @Test fun sameOrNewerReleasesAreNotOlder() {
        assertFalse(AlpineReleaseCore.isOlder("3.25.0", "3.25.0"))
        assertFalse(AlpineReleaseCore.isOlder("3.25.1", "3.25.0"))
        assertFalse(AlpineReleaseCore.isOlder("3.26.0", "3.25.0"))
        assertFalse(AlpineReleaseCore.isOlder("3.25", "3.25.0"))
    }

    @Test fun unparsableVersionsAreNeverOlder() {
        assertFalse(AlpineReleaseCore.isOlder("", "3.25.0"))
        assertFalse(AlpineReleaseCore.isOlder("3.x", "3.25.0"))
        assertFalse(AlpineReleaseCore.isOlder("3.24.2", "edge"))
    }

    @Test fun branchOfTakesMajorAndMinor() {
        assertEquals("3.25", AlpineReleaseCore.branchOf("3.25.0"))
        assertEquals("3.24", AlpineReleaseCore.branchOf("3.24.2"))
        assertNull(AlpineReleaseCore.branchOf("edge"))
        assertNull(AlpineReleaseCore.branchOf(""))
    }

    @Test fun repositoriesMoveToTheNewBranchAndKeepTheMirror() {
        val before = "https://dl-cdn.alpinelinux.org/alpine/v3.24/main\n" +
            "https://dl-cdn.alpinelinux.org/alpine/v3.24/community\n"
        val after = AlpineReleaseCore.repositoriesFor(before, "3.25")
        assertEquals(
            "https://dl-cdn.alpinelinux.org/alpine/v3.25/main\n" +
                "https://dl-cdn.alpinelinux.org/alpine/v3.25/community\n",
            after,
        )
    }

    @Test fun httpMirrorsAndCommentsSurvive() {
        val before = "# https://x/alpine/v3.24/main is a comment\n" +
            "http://mirror.example/alpine/v3.24/main\n" +
            "https://dl-cdn.alpinelinux.org/alpine/edge/main\n"
        val after = AlpineReleaseCore.repositoriesFor(before, "3.25")
        assertTrue(after.contains("# https://x/alpine/v3.24/main is a comment"))
        assertTrue(after.contains("http://mirror.example/alpine/v3.25/main"))
        assertTrue(after.contains("https://dl-cdn.alpinelinux.org/alpine/edge/main"))
    }

    @Test fun branchesInListsEachReleaseOnce() {
        val text = "https://a/alpine/v3.24/main\nhttps://a/alpine/v3.24/community\n# https://a/alpine/v3.23/main\n"
        assertEquals(listOf("3.24"), AlpineReleaseCore.branchesIn(text))
    }
}
