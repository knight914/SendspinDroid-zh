package com.sendspindroid.lyrics

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * How a Music Assistant reply is unwrapped, as plain Kotlin.
 *
 * The bug this guards against shipped once: the HTTP endpoint answers with the
 * bare result, so `player_queues/all` is a top-level array. A client that
 * insists on the `{"result": ...}` envelope turns every reply into "not JSON".
 */
class MaRpcResultTest {

    @Test
    fun `a bare array is the result`() {
        val result = unwrapRpcResult("""[{"queue_id":"up1"},{"queue_id":"up2"}]""")

        assertTrue(result is JsonArray)
        assertEquals(2, (result as JsonArray).size)
    }

    @Test
    fun `a bare object is the result`() {
        val result = unwrapRpcResult("""{"queue_id":"up1","state":"playing"}""")

        assertTrue(result is JsonObject)
        assertEquals("up1", (result as JsonObject)["queue_id"]?.let { (it as JsonPrimitive).content })
    }

    @Test
    fun `an envelope result is unwrapped`() {
        val result = unwrapRpcResult("""{"message_id":"1","result":[1,2,3]}""")

        assertTrue(result is JsonArray)
        assertEquals(3, (result as JsonArray).size)
    }

    @Test
    fun `an error code becomes an exception with the server details`() {
        try {
            unwrapRpcResult("""{"message_id":"1","error_code":12,"details":"bad token"}""")
            fail("expected MaRpcException")
        } catch (e: MaRpcException) {
            assertEquals("bad token", e.message)
        }
    }

    @Test
    fun `a non-JSON body says so`() {
        try {
            unwrapRpcResult("""<html>401</html>""", "player_queues/all")
            fail("expected MaRpcException")
        } catch (e: MaRpcException) {
            assertTrue(e.message!!.contains("not JSON"))
        }
    }

    @Test
    fun `a bare item list is the queue`() {
        // `player_queues/items` answers with the list itself, which is the same
        // shape mistake as the top-level array above, at a nested level.
        val result = unwrapRpcResult("""[{"queue_item_id":"a"},{"queue_item_id":"b"}]""")

        assertTrue(result is JsonArray)
        assertEquals(2, (result as JsonArray).size)
    }
}
