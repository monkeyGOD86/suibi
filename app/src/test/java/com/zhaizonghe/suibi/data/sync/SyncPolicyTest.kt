package com.zhaizonghe.suibi.data.sync

import org.junit.Assert.*
import org.junit.Test

class SyncPolicyTest {
    @Test fun missingFileAlwaysCreatesBackup() {
        assertEquals(SyncAction.UPLOAD, decideSync(null, null, false))
        assertEquals(SyncAction.UPLOAD, decideSync("etag:v1", null, true))
    }

    @Test fun unchangedRemoteOnlyUploadsDirtyData() {
        assertEquals(SyncAction.CURRENT, decideSync("etag:v1", "etag:v1", false))
        assertEquals(SyncAction.UPLOAD, decideSync("date:one", "date:one", true))
    }

    @Test fun changedRemoteNeverSilentlyOverwritesEdits() {
        assertEquals(SyncAction.DOWNLOAD, decideSync("etag:v1", "etag:v2", false))
        assertEquals(SyncAction.CONFLICT, decideSync("etag:v1", "etag:v2", true))
    }

    @Test fun initialSyncProtectsExistingNotesAndRestoresEmptyDevice() {
        val first = SyncRecord()
        assertEquals(SyncAction.CONFLICT, decideSync(null, "v1", first.forAccount("A", true).dirty))
        assertEquals(SyncAction.DOWNLOAD, decideSync(null, "v1", first.forAccount("A", false).dirty))
    }

    @Test fun restartRetainsBaselineAndDeletingLastNoteStillCounts() {
        val saved = SyncRecord("A", "etag:v1", 123L, "同步成功")
        assertEquals(saved, saved.forAccount("A", true))
        assertTrue(saved.copy(dirty = true).forAccount("A", false).dirty)
        val other = saved.forAccount("B", true)
        assertNull(other.version)
        assertTrue(other.dirty)
        assertEquals(0L, other.lastSuccess)
    }

    @Test fun normalizesRootAndTrailingSlash() {
        val paths = DavPaths.from("  HTTPS://DAV.JIANGUOYUN.COM:443/dav/// ")
        assertEquals(DEFAULT_DAV_SERVER, paths.base)
        assertEquals("https://dav.jianguoyun.com/dav/suibi/", paths.directory)
        assertEquals(paths.directory + "suibi-backup.zip", paths.backup)
        assertEquals("https://example.org/suibi/suibi-backup.zip", DavPaths.from("https://example.org").backup)
    }

    @Test fun preservesNestedPathsAndEncodedCharacters() {
        val path = DavPaths.from("https://example.org:8443/remote.php/dav/随笔/a%20b/")
        assertEquals("https://example.org:8443/remote.php/dav/%E9%9A%8F%E7%AC%94/a%20b/suibi/", path.directory)
        assertEquals(DavConfig(account = "me").identity(),
            DavConfig(server = DEFAULT_DAV_SERVER.trimEnd('/'), account = "me", password = "new").identity())
    }

    @Test fun rejectsUnsafeAndAmbiguousAddresses() {
        listOf("", "http://example.org/", "file:///a", "https://me@host/dav",
            "https://host/dir?x=1", "https://host/dav#fragment", "https://host:88888",
            "https://host/dav/%2e%2e", "https://host/dav/%0a").forEach { address ->
            assertThrows(IllegalArgumentException::class.java) { DavPaths.from(address) }
        }
    }
}
