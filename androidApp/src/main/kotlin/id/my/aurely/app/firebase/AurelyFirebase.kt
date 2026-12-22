package id.my.aurely.app.firebase

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Firebase services for the Aurely account backend.
 *
 * The google-services plugin reads only the checked-in configuration for project
 * `aurely-id`. Authentication flow and Firestore repositories are wired in
 * the next migration step.
 */
object AurelyFirebase {
    val auth: FirebaseAuth by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FirebaseAuth.getInstance()
    }

    val firestore: FirebaseFirestore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FirebaseFirestore.getInstance()
    }

    const val PROJECT_ID = "aurely-id"
}
