package com.aadil.novaupdater.community

import org.json.JSONObject

/**
 * Join once even if the local membership list was stale or a previous response was lost.
 * The schema grants INSERT for these fields but UPDATE only for notify. Rejoining must
 * never replace the user's existing notification choice. Changes use set_community_bell.
 */
internal suspend fun submitMembership(
    communityId: Long,
    userId: String,
    notify: Boolean,
    post: suspend (path: String, body: String, preference: String) -> Unit,
) {
    require(communityId > 0 && userId.isNotBlank()) { "Invalid membership" }
    val body = JSONObject()
        .put("community_id", communityId)
        .put("user_id", userId)
        .put("notify", notify)
    post("/rest/v1/community_members?on_conflict=community_id,user_id", body.toString(),
        "resolution=ignore-duplicates,return=minimal")
}
