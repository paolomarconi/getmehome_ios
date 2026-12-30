package ie.getmehome

import ie.getmehome.data.AppConfig
import ie.getmehome.data.AppInvite
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppInviteTest {
    @Test
    fun carriesTheStoreLinkAndTheWebsite() {
        val text = AppInvite.message
        assertTrue("https://apps.apple.com/ie/app/id6851111853\n" in text, text)
        assertTrue(text.endsWith(AppConfig.WEBSITE_URL), text)
        assertFalse("Android" in text || "Google" in text, text)
    }
}
