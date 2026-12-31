package com.aadil.novaupdater.community

/** All values are editable placeholders; no device data or account metadata is automatically collected. */
internal enum class DraftTemplate(val label: String, val text: String) {
    QUESTION("Question", "What I want to know:\n\nWhat I have tried:\n"),
    BUG("Bug report", "Device model (optional):\nAndroid / HyperOS build (optional):\n\nWhat happened:\n\nExpected behavior:\n\nSteps to reproduce:\n"),
    UPDATE("Update experience", "Device and region (optional):\nBuild (optional):\n\nWhat improved:\n\nWhat changed or got worse:\n\nBattery / performance observations:\n"),
    GUIDE("How-to guide", "What this guide covers:\n\nRequirements:\n\nSteps:\n\nExpected result:\n");

    /** Never replaces an existing draft or silently exceeds the composer limit. */
    fun addTo(body: String): String? {
        val next = if (body.isBlank()) text else body.trimEnd() + "\n\n" + text
        return next.takeIf { it.length <= 10_000 }
    }
}
