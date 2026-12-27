package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val PROFILE_PREF_ID = "profile"

class JarvisFirestoreRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeMessages(): Flow<List<ConversationMessage>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(120)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ConversationMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePreferences(): Flow<JarvisPreferences> = flow {
        val uid = requireUserId()
        val path = "users/$uid/preferences/$PROFILE_PREF_ID"
        emitAll(
            db.collection("users").document(uid).collection("preferences").document(PROFILE_PREF_ID)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        JarvisPreferences::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: JarvisPreferences(userId = uid)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMessage(
        role: String,
        content: String,
        languageCode: String,
        handledByModule: String? = null
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/messages"
        return try {
            val uid = requireUserId()
            val cleanRole = if (role == "model") "model" else "user"
            val cleanContent = content.trim().take(12000)
            require(cleanContent.isNotEmpty()) { "Message content cannot be blank." }
            val cleanLang = languageCode.trim().ifBlank { "en-IN" }.take(16)

            val docRef = db.collection("users").document(uid).collection("messages").document()
            docPath = docRef.path

            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "role" to cleanRole,
                "content" to cleanContent,
                "languageCode" to cleanLang,
                "handledByModule" to handledByModule?.take(64)?.takeIf { it.isNotBlank() },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(messageId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/messages/$messageId"
        return try {
            val uid = requireUserId()
            require(messageId.isNotBlank()) { "Message ID cannot be blank." }
            val docRef = db.collection("users").document(uid).collection("messages").document(messageId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllMessages(messageIds: List<String>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid/messages"
        return try {
            val col = db.collection("users").document(uid).collection("messages")
            messageIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id -> batch.delete(col.document(id)) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(prefs: JarvisPreferences): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/preferences/$PROFILE_PREF_ID"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("preferences").document(PROFILE_PREF_ID)
            docPath = docRef.path

            val safeName = prefs.preferredName.trim().ifBlank { "Sir" }.take(40)
            val safeMode = LanguageMode.fromRaw(prefs.languageMode).name
            val safeRate = prefs.speechRate.coerceIn(0.5, 2.0)
            val safePitch = prefs.speechPitch.coerceIn(0.5, 2.0)
            val safeModules = prefs.enabledModules.distinct().take(20)
            val safeVoice = prefs.selectedVoiceName?.trim()?.take(160)?.takeIf { it.isNotEmpty() }
            val safeInstructions = prefs.customInstructions?.trim()?.take(1000)?.takeIf { it.isNotEmpty() }

            val exists = docRef.get().await().exists()
            if (!exists) {
                val createPayload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "preferredName" to safeName,
                    "languageMode" to safeMode,
                    "wakeWordEnabled" to prefs.wakeWordEnabled,
                    "backgroundServiceEnabled" to prefs.backgroundServiceEnabled,
                    "lockScreenEnabled" to prefs.lockScreenEnabled,
                    "autoSpeakResponses" to prefs.autoSpeakResponses,
                    "speechRate" to safeRate,
                    "speechPitch" to safePitch,
                    "selectedVoiceName" to safeVoice,
                    "enabledModules" to safeModules,
                    "customInstructions" to safeInstructions,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mutableMapOf<String, Any?>(
                    "preferredName" to safeName,
                    "languageMode" to safeMode,
                    "wakeWordEnabled" to prefs.wakeWordEnabled,
                    "backgroundServiceEnabled" to prefs.backgroundServiceEnabled,
                    "lockScreenEnabled" to prefs.lockScreenEnabled,
                    "autoSpeakResponses" to prefs.autoSpeakResponses,
                    "speechRate" to safeRate,
                    "speechPitch" to safePitch,
                    "enabledModules" to safeModules,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeVoice != null) updatePayload["selectedVoiceName"] = safeVoice
                if (safeInstructions != null) updatePayload["customInstructions"] = safeInstructions
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
