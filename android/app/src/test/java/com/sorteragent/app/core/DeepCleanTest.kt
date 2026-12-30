package com.sorteragent.app.core

import com.sorteragent.app.data.DeepClean
import com.sorteragent.app.data.DeepClean.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepCleanTest {
    private val r = "/storage/emulated/0"
    private val rules = Exclusions.parse(Exclusions.DEFAULT_RULES.joinToString("\n"))

    @Test fun allowsMediaAndCaches() {
        assertTrue(DeepClean.isDeletable(r, "$r/DCIM/Screenshots/sorted/Code/Screenshot_1.png", Kind.DUP, rules))
        assertTrue(DeepClean.isDeletable(r, "$r/Pictures/Screenshots/a.jpg", Kind.NEAR, rules))
        assertTrue(DeepClean.isDeletable(r, "$r/DCIM/Screenshots/tiny.png", Kind.SHOTJUNK, rules))
        assertTrue(DeepClean.isDeletable(r, "$r/Download/movie.mkv", Kind.LARGE, rules))
        assertTrue(DeepClean.isDeletable(r, "$r/DCIM/.thumbnails", Kind.CACHE, rules))
        assertTrue(DeepClean.isDeletable(r, "$r/Pictures/.cache", Kind.CACHE, rules))
    }

    @Test fun refusesUnsafePaths() {
        assertFalse(DeepClean.isDeletable(r, "$r/Android/data/com.whatsapp/files/x.jpg", Kind.DUP, rules))
        assertFalse(DeepClean.isDeletable(r, "$r/Android/obb/x", Kind.CACHE, rules))
        assertFalse(DeepClean.isDeletable(r, "$r/Sorter Holding/WhatsApp duplicates/a.jpg", Kind.DUP, rules))
        assertFalse(DeepClean.isDeletable(r, "$r/../0/DCIM/a.jpg", Kind.DUP, rules))
        assertFalse(DeepClean.isDeletable(r, "/data/data/x", Kind.LARGE, rules))
        assertFalse(DeepClean.isDeletable(r, "$r/Download/app.apk", Kind.NEAR, rules))
        assertFalse(DeepClean.isDeletable(r, "$r/DCIM/Camera", Kind.CACHE, rules))
        assertFalse(DeepClean.isDeletable(r, "$r/MyBank/a.jpg", Kind.DUP, rules))
        assertFalse(DeepClean.isDeletable(r, "$r/Download", Kind.LARGE, rules))
    }

    @Test fun keepsOriginalOutsideSortedThenOldest() {
        assertEquals("$r/DCIM/Screenshots/a.png", DeepClean.pickKeeper(listOf(
            "$r/DCIM/Screenshots/sorted/Code/a.png" to 1L, "$r/DCIM/Screenshots/a.png" to 5L)))
        assertEquals("b", DeepClean.pickKeeper(listOf("c" to 9L, "b" to 3L)))
    }

    @Test fun hammingDistance() {
        assertEquals(0, DeepClean.hamming(0L, 0L))
        assertEquals(2, DeepClean.hamming(0b1011L, 0b0001L))
    }
}
