package com.gituploader.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubLinksTest {
    @Test fun parsesCommonLinks() {
        assertEquals(GhLink.RepoLink("o", "r"), GitHubLinks.parse("https://github.com/o/r"))
        assertEquals(GhLink.RepoLink("o", "r"), GitHubLinks.parse("https://github.com/o/r.git"))
        assertEquals(GhLink.PullLink("o", "r", 12), GitHubLinks.parse("https://github.com/o/r/pull/12/files"))
        assertEquals(GhLink.IssueLink("o", "r", 5), GitHubLinks.parse("github.com/o/r/issues/5#issuecomment-1"))
        assertEquals(GhLink.CommitLink("o", "r", "abcdef1"), GitHubLinks.parse("https://github.com/o/r/commit/abcdef1"))
        assertEquals(GhLink.RunLink("o", "r", 99), GitHubLinks.parse("https://github.com/o/r/actions/runs/99"))
        assertEquals(GhLink.FileLink("o", "r", "main/src/A.kt", false, 42), GitHubLinks.parse("https://github.com/o/r/blob/main/src/A.kt#L42"))
        assertNull(GitHubLinks.parse("https://github.com/settings/profile"))
        assertNull(GitHubLinks.parse("https://example.com/o/r"))
    }

    @Test fun branchWithSlashesIsMatchedAgainstRealBranches() {
        assertEquals("feature/x" to "src/A.kt", GitHubLinks.splitRef("feature/x/src/A.kt", listOf("main", "feature/x"), "main"))
        assertEquals("main" to "README.md", GitHubLinks.splitRef("main/README.md", listOf("main", "feature/x"), "main"))
    }
}
