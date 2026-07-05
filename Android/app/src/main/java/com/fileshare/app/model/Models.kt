package com.fileshare.app.model

data class DeviceInfo(
    val id: String,
    val name: String,
    val platform: String,
    val ipAddress: String,
    val port: Int,
    var lastSeen: Long
)

data class TransferItem(
    val relativePath: String,
    val size: Long,
    val sourceUriString: String? = null // используется только на стороне отправителя
)

data class TransferHeader(
    val transferId: String,
    val senderName: String,
    val items: List<TransferItem>,
    val totalSize: Long
)

data class TransferResponseMsg(
    val accept: Boolean,
    val parallel: Int
)
