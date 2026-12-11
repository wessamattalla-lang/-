package com.example.data

import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.CameraNode
import com.example.model.CctvProject
import com.example.model.ChannelListFile
import com.example.model.MaterialItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ProjectRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")
    }

    fun observeCctvProjects(userId: String): Flow<List<CctvProject>> = flow {
        val path = "users/$userId/cctvProjects"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("cctvProjects")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CctvProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveCctvProject(project: CctvProject): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/cctvProjects"
        return try {
            val uid = requireUserId()
            val cleanSiteName = project.siteName.trim().take(120).ifEmpty { "موقع مراقبة جديد" }
            val cleanSpaceType = project.spaceType.trim().take(60).ifEmpty { "متجر" }
            val cleanCableType = project.cableType.trim().take(40).ifEmpty { "RG59+Power" }
            val cleanSummary = project.aiSummary.trim().take(2000)
            val width = project.roomWidthMeters.coerceIn(1.0, 500.0)
            val length = project.roomLengthMeters.coerceIn(1.0, 500.0)
            val height = project.ceilingHeightMeters.coerceIn(1.5, 50.0)
            val totalCable = project.totalCableMeters.coerceIn(0.0, 10000.0)
            val dvrX = project.dvrPositionX.coerceIn(0.0, 1.0)
            val dvrY = project.dvrPositionY.coerceIn(0.0, 1.0)
            val boundedCameras = project.cameras.take(24).map { cam ->
                mapOf(
                    "label" to cam.label.take(60),
                    "xNorm" to cam.xNorm.coerceIn(0.0, 1.0),
                    "yNorm" to cam.yNorm.coerceIn(0.0, 1.0),
                    "angleDeg" to cam.angleDeg,
                    "fovDeg" to cam.fovDeg.coerceIn(30.0, 180.0),
                    "rangeMeters" to cam.rangeMeters.coerceIn(1.0, 100.0),
                    "cableMeters" to cam.cableMeters.coerceIn(0.5, 500.0),
                    "cameraType" to cam.cameraType.take(40),
                    "lensMm" to cam.lensMm.coerceIn(1.8, 25.0),
                    "mountHeightMeters" to cam.mountHeightMeters.coerceIn(1.5, 30.0)
                )
            }
            val boundedMaterials = project.materials.take(30).map { mat ->
                mapOf(
                    "name" to mat.name.take(100),
                    "quantity" to mat.quantity.coerceAtLeast(1L),
                    "unit" to mat.unit.take(30),
                    "category" to mat.category.take(40)
                )
            }

            val isNew = project.id.isBlank()
            val docRef = if (isNew) {
                db.collection("users").document(uid).collection("cctvProjects").document()
            } else {
                db.collection("users").document(uid).collection("cctvProjects").document(project.id)
            }
            docPath = docRef.path

            if (isNew) {
                val payload = mapOf(
                    "userId" to uid,
                    "siteName" to cleanSiteName,
                    "spaceType" to cleanSpaceType,
                    "roomWidthMeters" to width,
                    "roomLengthMeters" to length,
                    "ceilingHeightMeters" to height,
                    "cableType" to cleanCableType,
                    "totalCableMeters" to totalCable,
                    "dvrPositionX" to dvrX,
                    "dvrPositionY" to dvrY,
                    "aiSummary" to cleanSummary,
                    "cameras" to boundedCameras,
                    "materials" to boundedMaterials,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updatePayload = mapOf(
                    "siteName" to cleanSiteName,
                    "spaceType" to cleanSpaceType,
                    "roomWidthMeters" to width,
                    "roomLengthMeters" to length,
                    "ceilingHeightMeters" to height,
                    "cableType" to cleanCableType,
                    "totalCableMeters" to totalCable,
                    "dvrPositionX" to dvrX,
                    "dvrPositionY" to dvrY,
                    "aiSummary" to cleanSummary,
                    "cameras" to boundedCameras,
                    "materials" to boundedMaterials,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (project.id.isBlank()) OperationType.CREATE else OperationType.UPDATE
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCctvProject(projectId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/cctvProjects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("cctvProjects").document(projectId)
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

    fun observeChannelLists(userId: String): Flow<List<ChannelListFile>> = flow {
        val path = "users/$userId/channelLists"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("channelLists")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChannelListFile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveChannelList(listFile: ChannelListFile): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/channelLists"
        return try {
            val uid = requireUserId()
            val cleanListName = listFile.listName.trim().take(120).ifEmpty { "ملف قنوات" }
            val cleanProcessor = listFile.processorType.trim().take(40).ifEmpty { "SUNPLUS_1506" }
            val cleanSat = listFile.satelliteName.trim().take(80).ifEmpty { "Nilesat 7.0°W" }
            val cleanSource = listFile.sourceFileName.trim().take(120)
            val boundedChannels = listFile.channels.take(400).mapIndexed { index, ch ->
                mapOf(
                    "number" to (index + 1).toLong(),
                    "name" to ch.name.trim().take(50).ifEmpty { "Channel ${index + 1}" },
                    "frequency" to ch.frequency.coerceIn(3000L, 13500L),
                    "polarity" to if (ch.polarity.uppercase().startsWith("H")) "H" else "V",
                    "symbolRate" to ch.symbolRate.coerceIn(500L, 45000L),
                    "category" to ch.category.trim().take(30).ifEmpty { "عام" },
                    "favorite" to ch.favorite,
                    "scrambled" to ch.scrambled,
                    "satelliteName" to ch.satelliteName.trim().take(40).ifEmpty { cleanSat }
                )
            }

            val isNew = listFile.id.isBlank()
            val docRef = if (isNew) {
                db.collection("users").document(uid).collection("channelLists").document()
            } else {
                db.collection("users").document(uid).collection("channelLists").document(listFile.id)
            }
            docPath = docRef.path

            if (isNew) {
                val payload = mapOf(
                    "userId" to uid,
                    "listName" to cleanListName,
                    "processorType" to cleanProcessor,
                    "satelliteName" to cleanSat,
                    "sourceFileName" to cleanSource,
                    "channels" to boundedChannels,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updatePayload = mapOf(
                    "listName" to cleanListName,
                    "processorType" to cleanProcessor,
                    "satelliteName" to cleanSat,
                    "sourceFileName" to cleanSource,
                    "channels" to boundedChannels,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (listFile.id.isBlank()) OperationType.CREATE else OperationType.UPDATE
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteChannelList(listId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/channelLists/$listId"
        return try {
            val uid = requireUserId()
            require(listId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("channelLists").document(listId)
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
}
