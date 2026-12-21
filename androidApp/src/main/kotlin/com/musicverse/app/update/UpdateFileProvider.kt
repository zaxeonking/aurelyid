package com.musicverse.app.update

import androidx.core.content.FileProvider

/** FileProvider khusus berkas pembaruan APK; subclass sendiri agar tidak bentrok dengan provider lain di manifest. */
class UpdateFileProvider : FileProvider()
