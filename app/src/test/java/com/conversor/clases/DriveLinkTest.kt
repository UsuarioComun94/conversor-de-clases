package com.conversor.clases

import org.junit.Assert.*
import org.junit.Test

class DriveLinkTest {
    @Test fun fileAndResourceKey() {
        assertEquals(DriveLink("abc_123", "key-abc"), DriveLink.parse("https://drive.google.com/file/d/abc_123/view?resourcekey=key-abc"))
    }
    @Test fun folder() {
        assertEquals(DriveLink("folder123", null), DriveLink.parse("https://drive.google.com/drive/u/0/folders/folder123"))
    }
    @Test fun query() {
        assertEquals(DriveLink("abc", null), DriveLink.parse("https://drive.google.com/open?id=abc"))
    }
    @Test fun rejectsUntrusted() {
        listOf("http://drive.google.com/file/d/abc/view", "https://drive.google.com.evil.test/open?id=abc",
            "https://evil.test@drive.google.com/open?id=abc", "https://drive.google.com/open?id=a&id=b",
            "https://drive.google.com/file/d/a%2Fb/view", "https://drive.google.com/open?id=../x",
            "https://drive.google.com:443/open?id=abc", "https://drive.google.com/other"
        ).forEach { assertTrue(it, runCatching { DriveLink.parse(it) }.isFailure) }
    }
}
