package com.dezzy.music.platforms

import com.dezzy.music.ui.screens.extractCookieValue
import com.dezzy.music.ui.screens.parseJsJsonObject
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPlatformClientsTest {

    @Test
    fun `every external platform exposes a distinct non-zero official brand icon`() {
        val icons = ExternalPlatform.entries.map { it.iconRes }
        assertTrue(icons.all { it != 0 })
        assertEquals(ExternalPlatform.entries.size, icons.toSet().size)
    }

    @Test
    fun `webview cookie extractor isolates tokens with base64 padding and rejects empty values`() {
        assertEquals(
            "arl_secret_12345",
            extractCookieValue("dzr_uniq_id=abc; arl=arl_secret_12345; sid=xyz", "arl"),
        )
        assertEquals(
            "Ao+Base64/Token==",
            extractCookieValue("""foo=1; media-user-token="Ao+Base64/Token=="; bar=2""", "media-user-token"),
        )
        assertEquals(
            "2-298412-999-oauth",
            extractCookieValue("sc_other=ignored; oauth_token=2-298412-999-oauth", "oauth_token"),
        )
        assertNull(extractCookieValue("arl=; sid=123", "arl"))
        assertNull(extractCookieValue("other=abc", "oauth_token"))
        assertNull(extractCookieValue(null, "arl"))
    }

    @Test
    fun `webview js bridge unquoter parses stringified chromium results and ignores nulls`() {
        val quoted = "\"{\\\"ut\\\":\\\"userTok99\\\",\\\"dt\\\":\\\"devJwt88\\\"}\""
        val appleObj = parseJsJsonObject(quoted)
        assertNotNull(appleObj)
        assertEquals("userTok99", appleObj!!.optString("ut"))
        assertEquals("devJwt88", appleObj.optString("dt"))

        val directObj = parseJsJsonObject("""{"at":"tidalAccessTokenOver30CharsLong12345"}""")
        assertNotNull(directObj)
        assertEquals("tidalAccessTokenOver30CharsLong12345", directObj!!.optString("at"))

        assertNull(parseJsJsonObject(null))
        assertNull(parseJsJsonObject("null"))
        assertNull(parseJsJsonObject("not-json"))
    }

    @Test
    fun `deezer profile and track parsers handle valid session and reject logged out zero user`() {
        val validProfileJson = JSONObject(
            """
            {
              "results": {
                "checkForm": "gw_token_777",
                "USER": {
                  "USER_ID": 424242,
                  "BLOG_NAME": "DezzyTester",
                  "USER_PICTURE": "abcdef123456"
                }
              }
            }
            """.trimIndent(),
        )
        val profile = DeezerPlatformClient.parseGwUserProfile("  arl_tok  ", validProfileJson)
        assertEquals("DezzyTester", profile.username)
        assertEquals("424242", profile.credentials.userId)
        assertEquals("arl_tok", profile.credentials.primaryToken)
        assertEquals("gw_token_777", profile.credentials.secondaryToken)
        assertEquals(
            "https://e-cdns-images.dzcdn.net/images/user/abcdef123456/250x250-000000-80-0-0.jpg",
            profile.avatarUrl,
        )

        val loggedOutJson = JSONObject("""{"results":{"USER":{"USER_ID":0}}}""")
        val failed = runCatching { DeezerPlatformClient.parseGwUserProfile("arl_tok", loggedOutJson) }
        assertTrue(failed.isFailure)
    }

    @Test
    fun `deezer playlists summary excludes loved status 4 and parses gw plus public tracks`() {
        val profileTabs = JSONObject(
            """
            {
              "results": {
                "TAB": {
                  "playlists": {
                    "data": [
                      {"PLAYLIST_ID": "10", "TITLE": "Tus me gusta", "STATUS": 4},
                      {"PLAYLIST_ID": "20", "TITLE": "Rock Mix", "STATUS": 0, "PLAYLIST_PICTURE": "img99", "PICTURE_TYPE": "playlist"}
                    ]
                  }
                }
              }
            }
            """.trimIndent(),
        )
        val playlists = DeezerPlatformClient.parseGwPlaylistsSummary(profileTabs)
        assertEquals(1, playlists.size)
        assertEquals("20", playlists[0].first)
        assertEquals("Rock Mix", playlists[0].second)
        assertEquals(
            "https://e-cdns-images.dzcdn.net/images/playlist/img99/500x500-000000-80-0-0.jpg",
            playlists[0].third,
        )

        val gwSongs = DeezerPlatformClient.parseGwSongs(
            JSONArray(
                """
                [
                  {"SNG_ID":"1001","SNG_TITLE":"Track One","ART_NAME":"Artist A","DURATION":185,"ALB_TITLE":"Album X","ALB_PICTURE":"pic1","EXPLICIT_LYRICS":1,"ISRC":"USXX12300001"},
                  {"SNG_ID":"","SNG_TITLE":"Broken Track"}
                ]
                """.trimIndent(),
            ),
        )
        assertEquals(1, gwSongs.size)
        assertEquals("1001", gwSongs[0].remoteId)
        assertEquals(185_000, gwSongs[0].durationMs)
        assertTrue(gwSongs[0].explicit)
        assertEquals("USXX12300001", gwSongs[0].isrc)

        val pubTracks = DeezerPlatformClient.parsePublicTracks(
            JSONArray(
                """
                [{"id":5005,"title":"Public Hit","duration":200,"explicit_lyrics":false,"isrc":"GB999","artist":{"name":"Band"},"album":{"title":"LP","cover_big":"https://img/big.jpg"}}]
                """.trimIndent(),
            ),
        )
        assertEquals(1, pubTracks.size)
        assertEquals("5005", pubTracks[0].remoteId)
        assertEquals(200_000, pubTracks[0].durationMs)
        assertFalse(pubTracks[0].explicit)
        assertEquals("GB999", pubTracks[0].isrc)
    }

    @Test
    fun `soundcloud profile track and client id parsers work and reject invalid user`() {
        val meJson = JSONObject("""{"id":998877,"username":"sc_user","avatar_url":"https://i1.sndcdn.com/ava.jpg"}""")
        val profile = SoundCloudPlatformClient.parseMeProfile("oauth_123", "clientIdAbcd1234567890", meJson)
        assertEquals("sc_user", profile.username)
        assertEquals("998877", profile.credentials.userId)

        val badProfile = runCatching {
            SoundCloudPlatformClient.parseMeProfile("oauth_123", "cid12345678901234567890", JSONObject("""{"id":0}"""))
        }
        assertTrue(badProfile.isFailure)

        val parsedTrack = SoundCloudPlatformClient.parseTrack(
            JSONObject(
                """
                {"id":333,"title":"Night Drive","duration":241000,"artwork_url":"https://i1.sndcdn.com/art-large.jpg","user":{"username":"SynthArtist"}}
                """.trimIndent(),
            ),
        )
        assertNotNull(parsedTrack)
        assertEquals("333", parsedTrack!!.remoteId)
        assertEquals("SynthArtist", parsedTrack.artist)
        assertEquals("https://i1.sndcdn.com/art-t500x500.jpg", parsedTrack.thumbnailUrl)
        assertNull(SoundCloudPlatformClient.parseTrack(JSONObject("""{"id":0,"title":"No Id"}""")))

        val extractedId = SoundCloudPlatformClient.extractClientIdFromJs(
            """var foo=1;module.exports={client_id:"AbCdEfGhIjKlMnOpQrStUvWx12"};""",
        )
        assertEquals("AbCdEfGhIjKlMnOpQrStUvWx12", extractedId)
    }

    @Test
    fun `apple music profile tracks and musickit jwt parsers handle valid and empty responses`() {
        val sfJson = JSONObject(
            """{"data":[{"id":"mx","attributes":{"name":"Mexico"}}]}""",
        )
        val profile = AppleMusicPlatformClient.parseStorefrontProfile("mut_token_123", "dev_jwt_456", sfJson)
        assertEquals("Apple Music (Mexico)", profile.username)
        assertEquals("MX", profile.credentials.countryCode)
        assertEquals("apple_MX", profile.credentials.userId)

        val emptySf = runCatching {
            AppleMusicPlatformClient.parseStorefrontProfile("mut_token_123", "dev_jwt_456", JSONObject("""{"data":[]}"""))
        }
        assertTrue(emptySf.isFailure)

        val tracks = AppleMusicPlatformClient.parseTracks(
            JSONArray(
                """
                [
                  {
                    "id": "i.123",
                    "attributes": {
                      "name": "Apple Song",
                      "artistName": "Singer",
                      "albumName": "Single",
                      "durationInMillis": 195400,
                      "contentRating": "explicit",
                      "artwork": {"url": "https://is1-ssl.mzstatic.com/image/thumb/{w}x{h}bb.jpg"},
                      "playParams": {"catalogId": "987654321"}
                    }
                  }
                ]
                """.trimIndent(),
            ),
        )
        assertEquals(1, tracks.size)
        assertEquals("987654321", tracks[0].remoteId)
        assertEquals(195400, tracks[0].durationMs)
        assertTrue(tracks[0].explicit)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/500x500bb.jpg", tracks[0].thumbnailUrl)

        val sampleJwt = "eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6QUJDMTIzIn0.eyJpc3MiOiJBcHBsZSJ9.c2lnbmF0dXJl"
        assertEquals(
            sampleJwt,
            AppleMusicPlatformClient.extractDeveloperJwtFromText("const cfg={token:\"$sampleJwt\"};"),
        )
    }

    @Test
    fun `tidal session user and track parsers normalize bearer prefix and album art`() {
        val sessionJson = JSONObject("""{"userId":777111,"countryCode":"MX","username":"fallback"}""")
        val userJson = JSONObject("""{"nickname":"TidalHiFi","picture":"1111-2222-3333"}""")
        val profile = TidalPlatformClient.parseSessionAndUser("Bearer eyJ_tidal_tok", sessionJson, userJson)
        assertEquals("eyJ_tidal_tok", profile.credentials.primaryToken)
        assertEquals("TidalHiFi", profile.username)
        assertEquals("MX", profile.credentials.countryCode)
        assertEquals("https://resources.tidal.com/images/1111/2222/3333/480x480.jpg", profile.avatarUrl)

        val invalidSession = runCatching {
            TidalPlatformClient.parseSessionAndUser("eyJ_tok", JSONObject("""{"userId":0}"""), null)
        }
        assertTrue(invalidSession.isFailure)

        val track = TidalPlatformClient.parseTrack(
            JSONObject(
                """
                {
                  "id": 555666,
                  "title": "Lossless Track",
                  "duration": 210,
                  "explicit": true,
                  "isrc": "QM24S2000123",
                  "artists": [{"name": "Primary Artist"}],
                  "album": {"title": "Master LP", "cover": "aa-bb-cc"}
                }
                """.trimIndent(),
            ),
        )
        assertNotNull(track)
        assertEquals("555666", track!!.remoteId)
        assertEquals("Primary Artist", track.artist)
        assertEquals(210_000, track.durationMs)
        assertTrue(track.explicit)
        assertEquals("QM24S2000123", track.isrc)
        assertEquals("https://resources.tidal.com/images/aa/bb/cc/640x640.jpg", track.thumbnailUrl)
    }
}
