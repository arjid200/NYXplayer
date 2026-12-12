package com.nyxplayer.app.tdlib

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TdlibManagerTest {

    @Test
    fun extractForwardedMedia_extractsVideoMessage() {
        val message = TdApi.Message().apply {
            id = 101L
            chatId = 202L
            date = 1_700_000_000
            senderId = TdApi.MessageSenderUser(555L)
            content = TdApi.MessageVideo().apply {
                video = TdApi.Video().apply {
                    fileName = "movie.mkv"
                    mimeType = "video/x-matroska"
                    video = TdApi.File().apply {
                        id = 77
                        size = 10_485_760L
                        remote = TdApi.RemoteFile().apply {
                            id = "remote_video_abc"
                            uniqueId = "unique_video_xyz"
                        }
                    }
                }
            }
        }

        val item = TdlibManager.extractForwardedMedia(message, allowedUserId = 0L)

        assertNotNull(item)
        assertEquals(202L, item!!.chatId)
        assertEquals(101L, item.messageId)
        assertEquals(77, item.fileId)
        assertEquals("movie.mkv", item.fileName)
        assertEquals(10_485_760L, item.fileSize)
        assertEquals("video/x-matroska", item.mimeType)
        assertEquals(555L, item.senderUserId)
        assertEquals("remote_video_abc", item.remoteFileId)
        assertEquals("unique_video_xyz", item.uniqueFileId)
    }

    @Test
    fun extractForwardedMedia_filtersByAllowedUserId() {
        val message = TdApi.Message().apply {
            id = 102L
            chatId = 202L
            date = 1_700_000_001
            senderId = TdApi.MessageSenderUser(999L)
            content = TdApi.MessageDocument().apply {
                document = TdApi.Document().apply {
                    fileName = "episode.mp4"
                    mimeType = "video/mp4"
                    document = TdApi.File().apply {
                        id = 88
                        size = 2_048L
                    }
                }
            }
        }

        assertNull(TdlibManager.extractForwardedMedia(message, allowedUserId = 555L))
        assertNotNull(TdlibManager.extractForwardedMedia(message, allowedUserId = 999L))
        assertNotNull(
            TdlibManager.extractForwardedMedia(
                message = message,
                allowedUserId = 555L,
                secondaryAllowedUserIds = setOf(999L)
            )
        )
    }

    @Test
    fun extractForwardedMedia_blocksDangerousDocumentExtensions() {
        val apkMessage = TdApi.Message().apply {
            id = 104L
            chatId = 202L
            date = 1_700_000_002
            senderId = TdApi.MessageSenderUser(555L)
            content = TdApi.MessageDocument().apply {
                document = TdApi.Document().apply {
                    fileName = "payload.apk"
                    mimeType = "application/vnd.android.package-archive"
                    document = TdApi.File().apply {
                        id = 89
                        size = 4_096L
                    }
                }
            }
        }

        assertNull(TdlibManager.extractForwardedMedia(apkMessage, allowedUserId = 555L))
    }

    @Test
    fun resolveNetworkType_mapsWifiMobileRoamingAndOfflineCorrectly() {
        assertEquals(
            TdApi.NetworkTypeWiFi::class.java,
            TdlibManager.resolveNetworkType(
                hasInternet = true,
                isWifiOrEthernet = true,
                isCellular = false,
                isRoaming = false
            )::class.java
        )
        assertEquals(
            TdApi.NetworkTypeWiFi::class.java,
            TdlibManager.resolveNetworkType(
                hasInternet = true,
                isWifiOrEthernet = false,
                isCellular = true,
                isRoaming = false
            )::class.java
        )
        assertEquals(
            TdApi.NetworkTypeWiFi::class.java,
            TdlibManager.resolveNetworkType(
                hasInternet = true,
                isWifiOrEthernet = false,
                isCellular = true,
                isRoaming = true
            )::class.java
        )
        assertEquals(
            TdApi.NetworkTypeNone::class.java,
            TdlibManager.resolveNetworkType(
                hasInternet = false,
                isWifiOrEthernet = true,
                isCellular = false,
                isRoaming = false
            )::class.java
        )
    }

    @Test
    fun extractForwardedMedia_ignoresNonMediaMessages() {
        val message = TdApi.Message().apply {
            id = 103L
            chatId = 202L
            senderId = TdApi.MessageSenderUser(555L)
            content = TdApi.MessageText()
        }

        assertNull(TdlibManager.extractForwardedMedia(message, allowedUserId = 0L))
    }

    @Test
    fun mergeMediaItems_deduplicatesAndSortsNewestFirst() {
        val older = ForwardedMediaItem(
            chatId = 1L,
            messageId = 10L,
            fileId = 1,
            fileName = "older.mp4",
            fileSize = 100L,
            mimeType = "video/mp4",
            senderUserId = 55L,
            receivedAtEpochSec = 1_000
        )
        val newer = ForwardedMediaItem(
            chatId = 1L,
            messageId = 20L,
            fileId = 2,
            fileName = "newer.mp4",
            fileSize = 200L,
            mimeType = "video/mp4",
            senderUserId = 55L,
            receivedAtEpochSec = 2_000
        )
        val refreshedOlder = older.copy(fileId = 99)

        val merged = TdlibManager.mergeMediaItems(
            existing = listOf(older),
            incoming = listOf(newer, refreshedOlder)
        )

        assertEquals(2, merged.size)
        assertEquals(20L, merged[0].messageId)
        assertEquals(10L, merged[1].messageId)
        assertEquals(99, merged[1].fileId)
    }
}
