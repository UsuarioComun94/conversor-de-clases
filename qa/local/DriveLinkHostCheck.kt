package com.conversor.clases
fun main() {
    check(DriveLink.parse("https://drive.google.com/file/d/abc_123/view?resourcekey=key-abc") == DriveLink("abc_123", "key-abc"))
    check(DriveLink.parse("https://drive.google.com/drive/u/0/folders/folder123") == DriveLink("folder123", null))
    check(DriveLink.parse("https://drive.google.com/open?id=abc") == DriveLink("abc", null))
    listOf("http://drive.google.com/file/d/abc/view", "https://drive.google.com.evil.test/open?id=abc", "https://evil.test@drive.google.com/open?id=abc", "https://drive.google.com/open?id=a&id=b", "https://drive.google.com/file/d/a%2Fb/view", "https://drive.google.com/open?id=../x", "https://drive.google.com:443/open?id=abc", "https://drive.google.com/other").forEach { check(runCatching { DriveLink.parse(it) }.isFailure) }
    println("DRIVE_LINK_HOST_PASS: 11/11")
}
