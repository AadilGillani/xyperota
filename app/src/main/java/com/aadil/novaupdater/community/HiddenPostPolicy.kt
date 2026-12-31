package com.aadil.novaupdater.community

/** Local display preference, not a moderation action. Stores only numeric post IDs. */
internal object HiddenPostPolicy {
    const val LIMIT = 10_000
    fun key(accountId: String?): String = "account_" + RoomDraftCodec.key(accountId?.let { "signed-in/$it" } ?: "guest")
    fun parse(values: Set<String>): Set<Long> = values.asSequence().mapNotNull { it.toLongOrNull() }
        .filter { it > 0 }.take(LIMIT).toSet()
    fun hide(current: Set<Long>, id: Long): Set<Long>? =
        if (id <= 0 || (id !in current && current.size >= LIMIT)) null else current + id
    fun restore(current: Set<Long>, id: Long): Set<Long> = current - id
}
