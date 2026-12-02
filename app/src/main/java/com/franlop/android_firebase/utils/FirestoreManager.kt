package com.franlop.android_firebase.utils
import com.google.firebase.FirebaseApp
import android.content.Context
import android.util.Log
import com.franlop.android_firebase.model.Note
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirestoreManager(context: Context) {
    private val firestore = FirebaseFirestore.getInstance(FirebaseApp.getInstance(), "default")

    private val auth = AuthManager(context)

    // Se consulta cada vez, así siempre es el usuario actual
    val userId: String?
        get() = auth.getCurrentUser()?.uid

    suspend fun addNote(note: Note) {
        val uid = userId
        if (uid == null) {
            Log.e("Firestore", "No hay usuario autenticado, no se guarda la nota")
            return
        }
        note.userId = uid
        try {
            val ref = firestore.collection("notes").add(note).await()
            Log.d("Firestore", "Nota guardada en el servidor con id ${ref.id}")
        } catch (e: Exception) {
            Log.e("Firestore", "Error al guardar la nota", e)
        }
    }

    suspend fun updateNote(note: Note) {
        val noteRef = note.id?.let { firestore.collection("notes").document(it) }
        noteRef?.set(note)?.await()
    }

    suspend fun deleteNote(noteId: String) {
        val noteRef = firestore.collection("notes").document(noteId)
        noteRef.delete().await()
    }

    fun getNotesFlow(): Flow<List<Note>> = callbackFlow {
        // Sin orderBy para no necesitar un índice compuesto; se ordena en código
        val notesRef = firestore.collection("notes")
            .whereEqualTo("userId", userId)

        val subscription = notesRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e("Firestore", "Error al escuchar notas", error)
                return@addSnapshotListener
            }
            snapshot?.let { querySnapshot ->
                val notes = mutableListOf<Note>()
                for (document in querySnapshot.documents) {
                    val note = document.toObject(Note::class.java)
                    note?.id = document.id
                    note?.let { notes.add(it) }
                }
                trySend(notes.sortedBy { it.title }).isSuccess
            }
        }
        awaitClose { subscription.remove() }
    }
}