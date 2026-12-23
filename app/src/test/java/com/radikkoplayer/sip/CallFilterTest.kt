package com.radikkoplayer.sip

import com.radikkoplayer.sip.CallFilter.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class CallFilterTest {
    private fun kind(number: String, raw: String = "<sip:$number@192.168.0.10>") = CallFilter.classify(number, raw)

    @Test fun normalNumbers() {
        listOf("0312345678", "0451234567", "09012345678", "08012345678", "07012345678",
            "05012345678", "0120123456", "08001234567", "0570123456").forEach {
            assertEquals(it, Kind.NORMAL, kind(it))
        }
    }

    @Test fun extensions() {
        listOf("3", "21001", "91001", "110").forEach { assertEquals(it, Kind.EXTENSION, kind(it)) }
    }

    @Test fun invalidNumbers() {
        listOf("031234567", "03123456789", "0901234567", "090123456789", "0001234567",
            "0601234567", "1234567890", "012012345", "+81").forEach {
            assertEquals(it, Kind.INVALID, kind(it))
        }
        assertEquals(Kind.INVALID, CallFilter.classify("", "<sip:abc@example.com>"))
    }

    @Test fun international() {
        listOf("+12025550123", "+8613800138000", "0101234567890", "001234567").forEach {
            assertEquals(it, Kind.INTERNATIONAL, kind(it))
        }
    }

    @Test fun anonymous() {
        assertEquals(Kind.ANONYMOUS, CallFilter.classify("", "\"Anonymous\" <sip:anonymous@anonymous.invalid>"))
        assertEquals(Kind.ANONYMOUS, CallFilter.classify("", ""))
    }
}
