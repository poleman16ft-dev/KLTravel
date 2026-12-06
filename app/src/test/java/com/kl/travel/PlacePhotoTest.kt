package com.kl.travel

import com.kl.travel.net.PlacePhotoClient
import org.junit.Assert.*
import org.junit.Test

class PlacePhotoTest {
    @Test fun parsesFirstPhotoAndCredit() {
        val json = """{"places":[{"photos":[{"name":"places/ABC/photos/XYZ","widthPx":4000,"authorAttributions":[{"displayName":"Jane D","uri":"x"}]}]}]}"""
        val f = PlacePhotoClient.parseSearch(json)!!
        assertEquals("places/ABC/photos/XYZ", f.photoName); assertEquals("Jane D", f.credit)
    }

    @Test fun skipsPlacesWithoutPhotos() {
        assertNull(PlacePhotoClient.parseSearch("{}"))
        assertNull(PlacePhotoClient.parseSearch("""{"places":[{"photos":[]},{}]}"""))
        val f = PlacePhotoClient.parseSearch("""{"places":[{},{"photos":[{"name":"places/B/photos/2"}]}]}""")!!
        assertEquals("places/B/photos/2", f.photoName); assertNull(f.credit)
    }

    @Test fun photoUriMustBeHttps() {
        assertEquals("https://lh3.googleusercontent.com/a", PlacePhotoClient.parsePhotoUri("""{"photoUri":"https://lh3.googleusercontent.com/a"}"""))
        assertNull(PlacePhotoClient.parsePhotoUri("""{"photoUri":"http://x"}"""))
        assertNull(PlacePhotoClient.parsePhotoUri("{}"))
    }

    @Test fun cacheNameIsStableAndCaseInsensitive() {
        assertEquals(PlacePhotoClient.cacheName("The Strings", " Tokyo "), PlacePhotoClient.cacheName("the strings", "tokyo"))
        assertNotEquals(PlacePhotoClient.cacheName("A", "x"), PlacePhotoClient.cacheName("B", "x"))
    }

    // A well-known place's top text-search match is sometimes a sparse/duplicate listing with no photos
    // (e.g. a hotel where the #1 hit happens to carry none). Asking for several candidates, not just the
    // top one, and picking the first that actually has photos, catches those without an extra API call.
    @Test fun looksPastSeveralPhotolessCandidatesForTheOneWithAPhoto() {
        assertEquals(5, PlacePhotoClient.MAX_CANDIDATES)
        val json = """{"places":[{},{"photos":[]},{"photos":[]},{},{"photos":[{"name":"places/E/photos/1","authorAttributions":[{"displayName":"A Guest"}]}]}]}"""
        val f = PlacePhotoClient.parseSearch(json)!!
        assertEquals("places/E/photos/1", f.photoName); assertEquals("A Guest", f.credit)
    }
}
