package com.stoky.kyy

import androidx.test.platform.app.InstrumentationRegistry
import com.stoky.kyy.data.Data
import com.stoky.kyy.data.Store
import java.io.File
import org.junit.rules.ExternalResource

class SeedData(private val data: Data?) : ExternalResource() {
    override fun before() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "stoky.json")
        file.delete()
        data?.let { Store(file).save(it) }
    }
}
