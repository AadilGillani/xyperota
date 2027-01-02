package com.aadil.novaupdater.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.InspectorReport
import com.aadil.novaupdater.core.privacyReview

@Composable
internal fun PrivacyReviewCard(report: InspectorReport) {
    val review = remember(report) { report.privacyReview() }
    val points = review.points
    GlassCard {
        Text(
            if (points == null) stringResource(R.string.pr_partial)
            else stringResource(R.string.pr_score, points),
            color = if (points == null) Nova.Amber else Nova.Text,
            fontWeight = FontWeight.Bold,
        )
        Text(stringResource(R.string.pr_counts, review.requestedGroups, review.sdkLabels),
            color = Nova.Text, fontSize = 14.sp)
        Text(stringResource(if (review.pickedFile) R.string.pr_file else R.string.pr_installed),
            color = Nova.TextDim, fontSize = 13.sp)
        if (!review.pickedFile && review.monitoredRequests > 0) {
            val grants = review.grantFlags
            Text(
                if (grants == null) stringResource(R.string.pr_unavailable)
                else stringResource(R.string.pr_granted, grants, review.monitoredRequests),
                color = Nova.TextDim, fontSize = 13.sp,
            )
        }
        Text(stringResource(R.string.pr_explain), color = Nova.TextDim, fontSize = 12.sp)
    }
}
