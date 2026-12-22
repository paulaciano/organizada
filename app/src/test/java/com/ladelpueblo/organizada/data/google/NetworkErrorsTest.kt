package com.ladelpueblo.organizada.data.google

import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NetworkErrorsTest {
    @Test
    fun A8_networkErrorFromGoogle_countsAsNoConnection() {
        assertThrows(IOException::class.java) { translatingNetworkErrors { fail(CommonStatusCodes.NETWORK_ERROR) } }
        assertThrows(IOException::class.java) { deniedIfCanceled { fail(CommonStatusCodes.NETWORK_ERROR) } }
    }

    @Test
    fun A7_cancelling_countsAsNotGranted() =
        assertEquals(Authorization.Denied, deniedIfCanceled { fail(CommonStatusCodes.CANCELED) })

    @Test
    fun otherErrors_areNotHidden() {
        assertThrows(ApiException::class.java) { deniedIfCanceled { fail(CommonStatusCodes.DEVELOPER_ERROR) } }
    }

    private fun fail(status: Int): Nothing = throw ApiException(Status(status))
}
