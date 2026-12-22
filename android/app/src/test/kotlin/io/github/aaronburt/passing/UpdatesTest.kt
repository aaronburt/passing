package io.github.aaronburt.passing

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdatesTest {
    @Test
    fun readsAGitHubRelease() {
        val release = parseRelease(
            """{"tag_name":"v0.12","html_url":"https://example/r","assets":[
                {"name":"passing.apk","browser_download_url":"https://example/passing.apk"}]}""",
        )
        assertEquals(Release(12, "0.12", "https://example/passing.apk"), release)
    }
}
