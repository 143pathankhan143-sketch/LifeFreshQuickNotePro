package com.example.sync.remote

import com.example.sync.model.*
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class FirestoreSyncDataSource(
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseFirestore.getInstance() },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ownerActive: (String) -> Boolean = { uid ->
        try { FirebaseAuth.getInstance().currentUser?.let { !it.isAnonymous && it.uid == uid } == true } catch (_: Exception) { true }
    }
) : RemoteSyncDataSource {

    override suspend fun push(
        uid: String,
        mutations: List<RemoteMutation>
    ): PushBatchResult {
        if (mutations.isEmpty()) return PushBatchResult(emptyList())
        if (uid.isBlank()) return PushBatchResult(mutations.map {
            PushItemResult(it.mutationId, it.entityId, PushItemStatus.AUTH_REQUIRED, errorMessage = "Authenticated owner required")
        })

        val results = mutableListOf<PushItemResult>()
        val db = firestoreProvider()
        val collectionRef = db.collection("users").document(uid).collection("leads")

        for (input in mutations) {
            val mutation = input.copy(payload = input.payload.toMap())
            if (!ownerActive(uid)) {
                results.add(PushItemResult(mutation.mutationId, mutation.entityId, PushItemStatus.AUTH_REQUIRED,
                    errorMessage = "Authenticated owner required", errorClass = SyncErrorClass.AUTH))
                continue
            }
            if (mutation.entityId.isBlank() || mutation.entityId == "." || mutation.entityId == ".." || '/' in mutation.entityId) {
                results.add(PushItemResult(mutation.mutationId, mutation.entityId, PushItemStatus.MALFORMED_LOCAL_MUTATION,
                    errorMessage = "Invalid document identifier", errorClass = SyncErrorClass.MALFORMED_DATA))
                continue
            }
            val nowUtc = clock()
            try {
                val docRef = collectionRef.document(mutation.entityId)
                val result = awaitTask(db.runTransaction { transaction ->
                    if (!ownerActive(uid)) return@runTransaction PushItemResult(mutation.mutationId, mutation.entityId,
                        PushItemStatus.AUTH_REQUIRED, errorMessage = "Authenticated owner required", errorClass = SyncErrorClass.AUTH)
                    val snapshot = transaction.get(docRef)
                    val decision = FirestorePushTransaction.decide(uid, mutation, snapshot.exists(), snapshot.data, nowUtc)
                    if (decision.write != null) {
                        if (!ownerActive(uid)) return@runTransaction PushItemResult(mutation.mutationId, mutation.entityId,
                            PushItemStatus.AUTH_REQUIRED, errorMessage = "Authenticated owner required", errorClass = SyncErrorClass.AUTH)
                        transaction.set(docRef, decision.write)
                    }
                    decision.result
                })
                results.add(result)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val classification = classifyFirestoreException(e)
                val status = when {
                    classification.errorClass == SyncErrorClass.AUTH -> PushItemStatus.AUTH_REQUIRED
                    classification.errorClass == SyncErrorClass.MALFORMED_DATA || !classification.isRetryable -> PushItemStatus.PERMANENT_FAILURE
                    else -> PushItemStatus.RETRYABLE_FAILURE
                }
                results.add(PushItemResult(mutation.mutationId, mutation.entityId, status, errorMessage = classification.message, errorClass = classification.errorClass))
            }
        }

        return PushBatchResult(results)
    }

    override suspend fun pull(
        uid: String,
        cursor: String?,
        pageSize: Int
    ): PullPage {
        if (uid.isBlank()) {
            return PullPage(emptyList(), null, false)
        }

        val db = firestoreProvider()
        var query = db.collection("users")
            .document(uid)
            .collection("leads")
            .orderBy(FieldPath.documentId())
            .limit(pageSize.toLong())

        if (!cursor.isNullOrBlank()) {
            query = query.startAfter(cursor)
        }

        val snapshot = awaitTask(query.get(Source.SERVER))
        val docs = snapshot.documents

        val records = mutableListOf<RemoteLeadRecord>()
        for (doc in docs) {
            try {
                if (!RemoteLeadMapper.ownerMatches(doc.data, uid)) {
                    records.add(RemoteLeadMapper.malformedRecord(doc.id, doc.data, fingerprintContent = false))
                    continue
                }
                val record = RemoteLeadMapper.mapToRemoteLeadRecord(doc.id, doc.data)
                if (!RemoteLeadMapper.documentIdMatches(doc.id, doc.data)) {
                    if (record.isDraft) records.add(record.copy(id = doc.id))
                    else records.add(RemoteLeadMapper.malformedRecord(doc.id, doc.data))
                } else records.add(record)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                records.add(RemoteLeadMapper.malformedRecord(doc.id, doc.data))
            }
        }

        val nextCursor = if (docs.size == pageSize && docs.isNotEmpty()) {
            docs.last().id
        } else {
            null
        }

        return PullPage(
            records = records,
            nextCursor = nextCursor,
            hasMore = nextCursor != null
        )
    }

    private suspend fun <T> awaitTask(task: Task<T>): T = suspendCancellableCoroutine { continuation ->
        task.addOnSuccessListener { result ->
            if (continuation.isActive) continuation.resume(result)
        }.addOnFailureListener { exception ->
            if (continuation.isActive) continuation.resumeWithException(exception)
        }.addOnCanceledListener {
            if (continuation.isActive) continuation.cancel(kotlinx.coroutines.CancellationException("Firestore task cancelled"))
        }
    }

    companion object {
        fun classifyFirestoreException(e: Exception): RetryClassification {
            if (e is FirebaseFirestoreException) {
                return when (e.code) {
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                    FirebaseFirestoreException.Code.ABORTED -> {
                        RetryClassification(
                            isRetryable = true,
                            errorClass = SyncErrorClass.NETWORK,
                            message = "Temporary network error: ${e.code}"
                        )
                    }
                    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> {
                        RetryClassification(true, SyncErrorClass.RATE_LIMIT, "Temporary rate limit: ${e.code}")
                    }
                    FirebaseFirestoreException.Code.UNAUTHENTICATED,
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> {
                        RetryClassification(
                            isRetryable = false,
                            errorClass = SyncErrorClass.AUTH,
                            message = "Authentication or permission denied: ${e.code}"
                        )
                    }
                    FirebaseFirestoreException.Code.INVALID_ARGUMENT,
                    FirebaseFirestoreException.Code.NOT_FOUND,
                    FirebaseFirestoreException.Code.ALREADY_EXISTS,
                    FirebaseFirestoreException.Code.FAILED_PRECONDITION,
                    FirebaseFirestoreException.Code.OUT_OF_RANGE -> {
                        RetryClassification(
                            isRetryable = false,
                            errorClass = SyncErrorClass.MALFORMED_DATA,
                            message = "Invalid arguments or document state"
                        )
                    }
                    else -> {
                        RetryClassification(
                            isRetryable = true,
                            errorClass = SyncErrorClass.SERVER,
                            message = "Server error: ${e.code}"
                        )
                    }
                }
            }

            val isIoOrTimeout = e is java.io.IOException || e is java.net.SocketTimeoutException || e is java.net.UnknownHostException

            return RetryClassification(
                isRetryable = isIoOrTimeout,
                errorClass = if (isIoOrTimeout) SyncErrorClass.NETWORK else SyncErrorClass.UNKNOWN,
                message = if (isIoOrTimeout) "Network connection failed. Please try again." else "Sync could not complete. Please try again."
            )
        }
    }
}
