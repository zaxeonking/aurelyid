package id.my.aurely.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import id.my.aurely.app.designsystem.DesignSystemGallery

/** Fase 19.3: layar galeri design system untuk uji visual di perangkat. Hanya ada di build debug. */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DesignSystemGallery() }
    }
}
