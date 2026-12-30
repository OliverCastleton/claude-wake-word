package app.wakeword.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class PhraseTokenizerTest {
    private val tokenizer = PhraseTokenizer(File("src/main/assets/phrase/bpe.vocab").readText())

    /** The expected pieces were produced by SentencePiece itself from the model's bpe.model. */
    @Test
    fun matchesSentencePiece() {
        val cases = javaClass.getResourceAsStream("/phrase_tokens.tsv")!!.bufferedReader().readLines()
        for (line in cases) {
            val (phrase, pieces) = line.split('\t')
            assertEquals(phrase, pieces.split(' '), tokenizer.encode(phrase))
        }
    }

    @Test
    fun refusesPhrasesThatWouldMisfireOrCannotBeSpelt() {
        assertNull(tokenizer.encode("Jarvis"))
        assertNull(tokenizer.encode("hey jarvis 2"))
        assertNull(tokenizer.encode("ehi così"))
        assertNotNull(tokenizer.encode("  Hey   Claude "))
    }
}
