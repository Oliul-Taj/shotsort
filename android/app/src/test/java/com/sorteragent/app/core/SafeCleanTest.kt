package com.sorteragent.app.core

import com.sorteragent.app.data.SafeClean
import com.sorteragent.app.data.SafeClean.Kind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeCleanTest {
    private val r = "/storage/emulated/0"
    private val rules = Exclusions.parse(Exclusions.DEFAULT_RULES.joinToString("\n"))

    @Test fun allowsOnlyJunk() {
        assertTrue(SafeClean.isDeletable(r, "$r/DCIM/.thumbnails", Kind.THUMBS, rules))
        assertTrue(SafeClean.isDeletable(r, "$r/MIUI/debug_log/x.log", Kind.JUNK, rules))
        assertTrue(SafeClean.isDeletable(r, "$r/Download/old.apk", Kind.APK, rules))
        assertTrue(SafeClean.isDeletable(r, "$r/EmptyThing", Kind.EMPTY, rules))
    }

    @Test fun refusesEverythingElse() {
        assertFalse(SafeClean.isDeletable(r, "/data/data/com.whatsapp", Kind.JUNK, rules))
        assertFalse(SafeClean.isDeletable(r, "/data/app/com.facebook.katana", Kind.APK, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/../0/DCIM/Camera", Kind.JUNK, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/DCIM/Camera/IMG_1.jpg", Kind.THUMBS, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/Android/data/com.whatsapp/.thumbnails", Kind.THUMBS, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/Download/report.pdf", Kind.APK, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/Download/sub/old.apk", Kind.APK, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/Documents", Kind.EMPTY, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/WhatsApp", Kind.EMPTY, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/Android/obb", Kind.EMPTY, rules))
        assertFalse(SafeClean.isDeletable(r, "$r", Kind.EMPTY, rules))
        assertFalse(SafeClean.isDeletable(r, "$r/MyBank/.thumbnails", Kind.THUMBS, rules))
    }
}
