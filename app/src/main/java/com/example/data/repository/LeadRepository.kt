package com.example.data.repository

import com.example.data.database.LeadDao
import com.example.data.database.LeadEntity
import com.example.sync.LeadSyncMutationCoordinator
import com.example.sync.LeadWriteOrigin
import kotlinx.coroutines.flow.Flow

class LeadRepository(
    private val leadDao: LeadDao,
    private val mutationCoordinator: LeadSyncMutationCoordinator? = null
) {
    fun getAllLeads(ownerUid: String): Flow<List<LeadEntity>> = leadDao.getAllLeads(ownerUid)

    suspend fun getLeadById(id: String, ownerUid: String): LeadEntity? = leadDao.getLeadById(id, ownerUid)

    suspend fun getAllLeadsList(ownerUid: String): List<LeadEntity> = leadDao.getAllLeadsList(ownerUid)

    suspend fun claimUnownedLeads(ownerUid: String): Int = leadDao.claimUnownedLeads(ownerUid)

    suspend fun insertLead(lead: LeadEntity, origin: LeadWriteOrigin = LeadWriteOrigin.LOCAL_USER, scheduleSync: Boolean = true) {
        require(lead.ownerUid.isNotBlank()) { "Cannot insert lead with blank ownerUid" }
        if (mutationCoordinator != null) {
            mutationCoordinator.upsertLead(lead, origin, scheduleSync)
        } else if ((origin != LeadWriteOrigin.REMOTE_SYNC && origin != LeadWriteOrigin.REMOTE_RESTORE) || !lead.isDraft) {
            // Direct DAO construction is reserved for isolated tests/local-only callers.
            leadDao.insertLead(lead)
        }
    }

    /** A restore is reported only when the coordinator actually accepted it; never queues an upload. */
    suspend fun restoreLead(lead: LeadEntity): Boolean {
        require(lead.ownerUid.isNotBlank()) { "Cannot restore lead with blank ownerUid" }
        if (lead.isDraft) return false
        if (mutationCoordinator != null) return mutationCoordinator.restoreLead(lead)
        leadDao.insertLead(lead) // Isolated direct-DAO callers; production supplies the coordinator.
        return true
    }

    suspend fun insertLeads(leads: List<LeadEntity>, origin: LeadWriteOrigin = LeadWriteOrigin.LOCAL_USER, scheduleSync: Boolean = true) {
        require(leads.all { it.ownerUid.isNotBlank() }) { "Cannot insert leads with blank ownerUid" }
        if (mutationCoordinator != null) {
            mutationCoordinator.upsertLeads(leads, origin, scheduleSync)
        } else {
            val allowed = if (origin == LeadWriteOrigin.REMOTE_SYNC || origin == LeadWriteOrigin.REMOTE_RESTORE) leads.filterNot { it.isDraft } else leads
            if (allowed.isNotEmpty()) leadDao.insertLeads(allowed)
        }
    }

    suspend fun deleteLeadById(id: String, ownerUid: String, origin: LeadWriteOrigin = LeadWriteOrigin.LOCAL_USER) {
        if (mutationCoordinator != null) {
            mutationCoordinator.deleteLead(id, ownerUid, origin)
        } else {
            leadDao.deleteLeadById(id, ownerUid)
        }
    }

    suspend fun clearLeadsForUser(ownerUid: String) {
        leadDao.clearLeadsForUser(ownerUid)
    }

    suspend fun clearAllLeads() {
        leadDao.clearAllLeads()
    }
}
