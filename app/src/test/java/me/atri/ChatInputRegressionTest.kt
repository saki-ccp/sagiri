package me.atri

import me.atri.data.api.buildOpenAiEndpoint
import me.atri.ui.chat.extractTodoCompletion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatInputRegressionTest {
    @Test
    fun completionCommandsReturnTheTask() {
        assertEquals("买牛奶", extractTodoCompletion("完成：买牛奶"))
        assertEquals("买牛奶", extractTodoCompletion("买牛奶完成了。"))
        assertEquals("买牛奶", extractTodoCompletion("买牛奶已完成"))
        assertNull(extractTodoCompletion("我还有什么没完成？"))
    }

    @Test
    fun modelEndpointsKeepTheProxyPrefixAndQuery() {
        assertEquals("https://example.test/v1/models", buildOpenAiEndpoint("https://example.test/", "models"))
        assertEquals(
            "https://example.test/proxy/v1/models?api-version=1",
            buildOpenAiEndpoint("https://example.test/proxy/v1/chat/completions?api-version=1", "models")
        )
        assertEquals(
            "https://example.test/proxy/chat/completions",
            buildOpenAiEndpoint("https://example.test/proxy/models", "chat/completions")
        )
        assertNull(buildOpenAiEndpoint("not a URL", "models"))
    }
}
