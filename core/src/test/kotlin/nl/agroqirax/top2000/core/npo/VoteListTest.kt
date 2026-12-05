package nl.agroqirax.top2000.core.npo

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoteListTest {
    /** A page shaped like npo.nl's (Dec 2026): flight text split over script chunks, JSON-escaped. */
    private fun page(vararg flight: String) = buildString {
        append("<!DOCTYPE html><html><head><title>Mijn Stemlijst | NPO Radio 2 Top 2000</title></head><body>")
        append("<script>(self.__next_f=self.__next_f||[]).push([0])</script>")
        flight.forEach { append("<script>self.__next_f.push([1,${JsonPrimitive(it)}])</script>") }
        append("</body></html>")
    }

    private val props = """25:["${'$'}","${'$'}Lac",null,{"data":{"chapter1":"stem","page":"share"},"children":[["${'$'}","${'$'}Lad",null,{"userName":"Sam"}],""" +
        """["${'$'}","${'$'}Laf",null,{"tracks":[""" +
        """{"artist":"Queen","audioPreview":"https://assets.example/a.mpeg","id":"01a2149f-0000-7000-8000-000000000001","image":{"default":"https://assets.example/queen.webp","name":"queen"},"title":"Bohemian Rhapsody"},""" +
        """{"artist":"No Doubt","id":"01a2149f-0000-7000-8000-000000000002","image":{"default":"https://assets.example/nd.webp"},"title":"Don't Speak"},""" +
        """{"artist":"The Mamas & The Papas","id":"01a2149f-0000-7000-8000-000000000003","title":"California Dreamin' {live}"}""" +
        """]}]]}]""" + "\n"

    @Test
    fun readsTheSongsAndTheVoter() {
        val list = VoteListPage.parse(page("1:\"${'$'}Sreact.fragment\"\n", props))!!
        assertEquals("Sam", list.voter)
        assertEquals(
            listOf(
                VotedSong("Queen", "Bohemian Rhapsody", "https://assets.example/queen.webp"),
                VotedSong("No Doubt", "Don't Speak", "https://assets.example/nd.webp"),
                VotedSong("The Mamas & The Papas", "California Dreamin' {live}", null),
            ),
            list.songs,
        )
    }

    @Test
    fun theListMaySpanChunks() {
        val cut = props.indexOf("No Doubt")
        val list = VoteListPage.parse(page(props.substring(0, cut), props.substring(cut)))!!
        assertEquals(3, list.songs.size)
        assertEquals("Don't Speak", list.songs[1].title)
    }

    @Test
    fun anUnknownVoterIsNoName() {
        val list = VoteListPage.parse(page(props.replace("\"Sam\"", "\"${'$'}undefined\"")))!!
        assertNull(list.voter)
        assertEquals(3, list.songs.size)
    }

    @Test
    fun otherPagesHaveNoList() {
        assertNull(VoteListPage.parse(page("""0:{"P":null,"b":"build"}""" + "\n")))
        assertNull(VoteListPage.parse("<html>Not found</html>"))
        assertNull(VoteListPage.parse(page("""25:{"tracks":[]}""")))
    }
}
