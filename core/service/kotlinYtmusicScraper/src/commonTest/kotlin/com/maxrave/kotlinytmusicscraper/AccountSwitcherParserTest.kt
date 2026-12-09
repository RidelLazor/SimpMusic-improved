package com.maxrave.kotlinytmusicscraper

import com.maxrave.kotlinytmusicscraper.models.response.AccountSwitcherEndpointResponse
import com.maxrave.kotlinytmusicscraper.models.response.toListAccountInfo
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountSwitcherParserTest {
    @Test fun readsAllAccountSectionsRatherThanOnlyTheFirst() {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        val payload = """
            {"code":"SUCCESS","data":{"contents":[
              {"accountSectionListRenderer":{"contents":[
                {"accountItemSectionRenderer":{"contents":[{"accountItem":{"accountName":{"simpleText":"First"},"channelHandle":{"simpleText":"@first"}}}]}},
                {"accountItemSectionRenderer":{"contents":[{"accountItem":{"accountName":{"simpleText":"Second"},"channelHandle":{"simpleText":"@second"}}}]}}
              ]}},
              {"accountSectionListRenderer":{"contents":[
                {"accountItemSectionRenderer":{"contents":[{"accountItem":{"accountName":{"simpleText":"Third"},"isSelected":true,"channelHandle":{"simpleText":"@third"}}}]}}
              ]}}
            ]}}
        """.trimIndent()
        val result = json.decodeFromString<AccountSwitcherEndpointResponse>(payload).toListAccountInfo()
        assertEquals(listOf("Third", "First", "Second"), result.map { it.name })
    }
}
