package tw.taipei.veges.data.catalog

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class BundledTaxonomyChecksumTest {
    @Test
    fun `published bundled taxonomy matches reviewed canonical checksum`() {
        val raw = File("src/main/assets/taxonomy/candidate-taxonomy.json").readText()

        assertEquals(
            "e844edc2fd77e75dd860525cb847e8a1aaadf8f1c9d524ffe25406d7c07d13ea",
            computeBundledTaxonomyChecksum(raw),
        )
    }
}
