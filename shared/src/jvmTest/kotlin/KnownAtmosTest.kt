import com.music.bitchord.data.KnownAtmos
import kotlin.test.*

class KnownAtmosTest {
    @Test fun aSongIsKnownUnderEveryConnection() {
        assertFalse(KnownAtmos.isKnown("src:a::1819438048"))
        KnownAtmos.learn("1819438048")
        assertTrue(KnownAtmos.isKnown("src:a::1819438048"))
        assertTrue(KnownAtmos.isKnown("src:b::1819438048"))
        assertFalse(KnownAtmos.isKnown("src:a::1819438049"))
    }
}
