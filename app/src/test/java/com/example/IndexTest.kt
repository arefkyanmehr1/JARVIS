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
    @Test fun localMessageAndFollowUp() {
        val app=ApplicationProvider.getApplicationContext<JarvisApplication>()
        val db=Index(app,"follow.db")
        try {
            val q="ببین آخرین پیامم به مادرم چی بوده؟"
            val names=mapOf("p1" to "مامان")
            db.append(listOf(Row(1,"p1","سلام",1000,true),Row(2,"p1","جواب",2000,false)),names)
            db.analyze(names)
            assertTrue(db.lastFor(q)!!.endsWith("سلام"))
            assertTrue(db.lastFor("آخرین پیام از مامان")!!.endsWith("جواب"))
            assertEquals(q,smsTurn("الان چی؟",listOf(q)))
            assertEquals(q,smsTurn("الان دسترسی دادم",listOf("الان چی؟",q)))
            assertEquals("الان چی؟",smsTurn("الان چی؟",listOf("سلام",q)))
            db.append(listOf(Row(3,"p2","متن خصوصی",3000,true)),mapOf("p2" to "مامان"))
            assertTrue(db.lastFor(q)!!.contains("شماره"))
        } finally {db.close();app.deleteDatabase("follow.db")}
    }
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
                    Row(id,"p"+(id%50),if(id==2L)"جلسه فردا" else "برنامه مسابقات $id",t+id*60000,id%3==0L)
                }
                db.append(batch,names)
                if(i==0) db.append(batch,names)
            }
            db.analyze(names)
            assertEquals(100000L,db.count())
            assertEquals(100000L,db.lastId())
            assertEquals(50,db.peers().size)
            assertTrue("مسابقات" in db.peers("سارا").single().hints)
            assertFalse(db.pending())
            assertEquals(2000,db.peers("سارا").single().count)
            assertEquals(2L,db.find(Filter("سارا","جلسه",t,t+600000),10).single().id)
            assertEquals(99951L,db.find(Filter("علي مهرابي",last=true),20).first().id)
            assertEquals("علی مهرابی",db.resolve("آخرین مکالمه من و علی مهرابی چی بود؟"))
            assertTrue(db.find(Filter("سارا","جلسه",t+600000),10).isEmpty())
            db.append(listOf(Row(100001L,"p1","یک درخواست جدید",t+120000L*60000,true)),names)
            assertTrue(db.pending())
            db.analyze(names)
            assertEquals(2000,db.peers("سارا").single().count)
            assertEquals(2001,db.peers("علی مهرابی").single().count)
            assertEquals(100001L,db.find(Filter("علی مهرابی",last=true),25).single().id)
            db.append(listOf(Row(100002L,"p99","نشانی",t,false)),mapOf("p99" to "سارا محمدی"))
            assertEquals(listOf("p2"),db.matchingPeople("سارا"))
            assertEquals(2,db.matchingPeople("سار").size)
        } finally {db.close();app.deleteDatabase("fixture.db")}
    }
}
