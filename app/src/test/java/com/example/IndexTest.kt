package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.archive.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class IndexTest {
    @Test fun bulkImportResumeAndRetrieval() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        val db=Index(app,"fixture.db")
        try {
            db.clear()
            val names=mapOf("p1" to "علی مهرابی","p2" to "سارا")
            val t=1700000000000L
            for(i in 0 until 250) {
                val batch=(1..400).map { n ->
                    val id=i*400L+n
                    Row(id,"p"+(id%50),if(id==2L)"جلسه فردا" else "پیام $id",t+id*60000,id%3==0L)
                }
                db.append(batch,names)
                if(i==0) db.append(batch,names)
            }
            db.analyze(names)
            assertEquals(100000L,db.count())
            assertEquals(100000L,db.lastId())
            assertEquals(50,db.peers().size)
            assertEquals(2000,db.peers("سارا").single().count)
            assertEquals(2L,db.find(Filter("سارا","جلسه",t,t+600000),10).single().id)
            assertEquals(99951L,db.find(Filter("علي مهرابي",last=true),20).first().id)
            assertEquals("علی مهرابی",db.resolve("آخرین مکالمه من و علی مهرابی چی بود؟"))
            assertTrue(db.find(Filter("سارا","جلسه",t+600000),10).isEmpty())
        } finally {db.close();app.deleteDatabase("fixture.db")}
    }
}
