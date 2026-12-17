package com.example.leads

import com.example.data.database.LeadEntity

/** Pure, unit-testable ownership rules for lead deep links and navigation routes. */
object LeadRouteSupport {
    fun canDisplayLead(lead: LeadEntity?, activeUid: String?): Boolean {
        if (lead == null || activeUid.isNullOrBlank()) return false
        return lead.ownerUid == activeUid && !lead.isDraft
    }

    /** Reminder/ringing intents are live app events; never resurrect deleted or archived targets. */
    fun canHandleLeadIntent(lead: LeadEntity?, activeUid: String?): Boolean {
        return canDisplayLead(lead, activeUid) && lead?.archived == false
    }
}
