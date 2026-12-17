package com.example.leads

import com.example.data.database.LeadEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeadRouteSupportTest {
    private fun lead(ownerUid: String, archived: Boolean = false, isDraft: Boolean = false) = LeadEntity(
        id = "lead-1",
        name = "Test Lead",
        mobile = "+910000000000",
        diseases = "[]",
        otherDisease = "",
        relation = "Friend",
        otherRelation = "",
        status = "Pending",
        reminderDate = "",
        reminderTime = "",
        reminderNote = "",
        reminderStatus = "None",
        archived = archived,
        isDraft = isDraft,
        ownerUid = ownerUid
    )

    @Test
    fun missingCrossAccountAndDraftLeadsCannotRender() {
        assertFalse(LeadRouteSupport.canDisplayLead(null, "user-a"))
        assertFalse(LeadRouteSupport.canDisplayLead(lead("user-b"), "user-a"))
        assertFalse(LeadRouteSupport.canDisplayLead(lead("user-a", isDraft = true), "user-a"))
        assertFalse(LeadRouteSupport.canDisplayLead(lead("user-a"), ""))
    }

    @Test
    fun ownerMatchedArchivedLeadCanBeDisplayedButCannotRing() {
        val archived = lead("user-a", archived = true)
        assertTrue(LeadRouteSupport.canDisplayLead(archived, "user-a"))
        assertFalse(LeadRouteSupport.canHandleLeadIntent(archived, "user-a"))
        assertTrue(LeadRouteSupport.canHandleLeadIntent(lead("user-a"), "user-a"))
    }
}
