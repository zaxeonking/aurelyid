package com.musicverse.shared.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateNotifyPolicyTest {
    @Test
    fun versiBaruBelumPernahDiberitahukanMemicuNotifikasi() {
        assertTrue(UpdateNotifyPolicy.shouldNotify("6.0.1", "6.0.2", null))
    }

    @Test
    fun versiSamaAtauLebihLamaTidakMemicu() {
        assertFalse(UpdateNotifyPolicy.shouldNotify("6.0.2", "6.0.2", null))
        assertFalse(UpdateNotifyPolicy.shouldNotify("6.0.3", "6.0.2", null))
    }

    @Test
    fun versiYangSudahDiberitahukanTidakDiulang() {
        assertFalse(UpdateNotifyPolicy.shouldNotify("6.0.1", "6.0.2", "6.0.2"))
        assertFalse(UpdateNotifyPolicy.shouldNotify("6.0.1", "v6.0.2", "6.0.2"))
    }

    @Test
    fun rilisLebihBaruLagiDiberitahukanUlang() {
        assertTrue(UpdateNotifyPolicy.shouldNotify("6.0.1", "6.0.3", "6.0.2"))
    }

    @Test
    fun versiBukanAngkaAtauTerpasangTakDiketahuiDiam() {
        assertFalse(UpdateNotifyPolicy.shouldNotify(null, "6.0.2", null))
        assertFalse(UpdateNotifyPolicy.shouldNotify("6.0.1", "nightly", null))
        assertFalse(UpdateNotifyPolicy.shouldNotify("dev", "6.0.2", null))
    }

    @Test
    fun notifikasiUsangSetelahTerpasang() {
        assertTrue(UpdateNotifyPolicy.isObsolete("6.0.2", "6.0.2"))
        assertTrue(UpdateNotifyPolicy.isObsolete("6.0.3", "6.0.2"))
        assertFalse(UpdateNotifyPolicy.isObsolete("6.0.1", "6.0.2"))
        assertFalse(UpdateNotifyPolicy.isObsolete("6.0.1", null))
        assertFalse(UpdateNotifyPolicy.isObsolete(null, "6.0.2"))
    }
}
