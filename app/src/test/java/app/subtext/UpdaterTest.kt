package app.subtext

class UpdaterTest {
    @org.junit.Test fun readsUpdateFile() {
        val sha = "a".repeat(64)
        val i = Updater.parse("""{"versionCode":1007,"versionName":"4.4","sha256":"$sha","notes":"Fixes"}""")!!
        org.junit.Assert.assertEquals(1007L, i.code)
        org.junit.Assert.assertEquals("4.4", i.name)
        org.junit.Assert.assertNull(Updater.parse("""{"versionCode":1007,"versionName":"4.4","sha256":"nope"}"""))
        org.junit.Assert.assertNull(Updater.parse("<html>"))
    }
}
