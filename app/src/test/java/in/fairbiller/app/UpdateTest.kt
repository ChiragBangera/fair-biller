package `in`.fairbiller.app

import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    private val page="https://github.com/ChiragBangera/fair-biller/releases/download/v2.2/Fair-Biller-2.2.apk"
    private val hash="b25f42d6238a6a91c2e783147d999a080d73a1564ee42e3bc1e042ee677f09e7"
    private fun answer(tag: String="v2.2", url: String=page, digest: String="\"sha256:$hash\"", more: String="")=
        """{"tag_name":"$tag"$more,"assets":[{"name":"notes.txt","browser_download_url":"x"},
            {"name":"Fair-Biller-2.2.apk","size":1638693,"digest":$digest,"browser_download_url":"$url"}]}"""

    @Test fun readsTheApkFromARelease() =
        assertEquals(Release("2.2",page,1638693,hash),readRelease(answer()))

    @Test fun refusesAnythingUnexpected() {
        assertNull(readRelease("not json"))
        assertNull(readRelease("{}"))
        assertNull(readRelease(answer(tag="../../x")))
        assertNull(readRelease(answer(url="https://example.com/Fair-Biller-2.2.apk")))
        assertNull(readRelease(answer(url=page.replace("https","http"))))
        assertNull(readRelease(answer(digest="null")))
        assertNull(readRelease(answer(digest="\"sha256:123\"")))
        assertNull(readRelease(answer(more=",\"prerelease\":true")))
    }

    @Test fun comparesVersionsAsNumbers() {
        assertTrue(isNewer("2.2","2.1"))
        assertTrue(isNewer("2.10","2.9"))
        assertTrue(isNewer("2.1.1","2.1"))
        assertFalse(isNewer("2.1","2.1"))
        assertFalse(isNewer("2.1.0","2.1"))
        assertFalse(isNewer("1.9","2.1"))
    }

    @Test fun checksAtMostOnceADay() {
        val day=86_400_000L
        assertTrue(checkDue(last=0,now=day*20000))
        assertFalse(checkDue(last=day*20000,now=day*20000+1000))
        assertTrue(checkDue(last=day*20000,now=day*20001))
        // A phone whose clock was set back must not stop checking.
        assertTrue(checkDue(last=day*20001,now=day*20000))
    }
}
