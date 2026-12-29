package com.ladelpueblo.organizada.ui.entry

import com.ladelpueblo.organizada.domain.Movement
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable

/** The open form, to find it again if Android closes the app in the background. */
data class Draft(val form: EntryForm, val original: Movement?, val split: SplitForm? = null) : Serializable {
    fun toBytes(): ByteArray = ByteArrayOutputStream().also { ObjectOutputStream(it).writeObject(this) }.toByteArray()

    companion object {
        /** Null if it was left by another version of the app. */
        fun from(bytes: ByteArray): Draft? =
            runCatching { ObjectInputStream(ByteArrayInputStream(bytes)).readObject() as Draft }.getOrNull()
    }
}
