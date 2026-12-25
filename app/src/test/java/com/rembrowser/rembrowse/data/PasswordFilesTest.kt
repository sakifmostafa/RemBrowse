package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.PasswordFiles.Written
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The files that passwords are imported from and exported to, behind Android's file picker. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PasswordFilesTest {

    /** A folder as the file picker's apps show it. */
    class FolderProvider : ContentProvider() {
        lateinit var folder: File
        var canWrite = true
        var canDelete = true
        private fun file(uri: Uri) = File(folder, uri.lastPathSegment!!)

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (mode == "r" && !file(uri).exists()) throw FileNotFoundException()
            if (mode != "r" && !canWrite) throw SecurityException()
            return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode))
        }

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            check(method == "android:deleteDocument" && canDelete) { "Not allowed" }
            @Suppress("DEPRECATION")
            file(extras!!.getParcelable("uri")!!).delete()
            return Bundle.EMPTY
        }

        override fun onCreate() = true
        override fun getType(uri: Uri) = "text/csv"
        override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?) = null
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
    }

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var provider: FolderProvider
    private val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
    private val files = PasswordFiles(resolver)
    private val uri = Uri.parse("content://$AUTHORITY/document/passwords.csv")
    private val onDisk by lazy { File(folder.root, "passwords.csv") }

    @Before
    fun setUp() {
        provider = Robolectric.setupContentProvider(FolderProvider::class.java, AUTHORITY)
        provider.folder = folder.root
    }

    @Test
    fun aFile_isReadUpToTheLimit() {
        onDisk.writeText("url,username")
        assertArrayEquals("url".toByteArray(), files.read(uri, limit = 3))
        assertArrayEquals("url,username".toByteArray(), files.read(uri, limit = 100))
    }

    @Test
    fun aFileThatIsGone_readsAsNothing() {
        assertNull(files.read(uri, limit = 100))
    }

    @Test
    fun aFileWrittenOver_keepsNothingOfTheOldOne() {
        onDisk.writeText("a longer file from last month")
        assertEquals(Written.ALL, files.write(uri, "new".toByteArray()))
        assertEquals("new", onDisk.readText())
    }

    @Test
    fun aFileThatCantBeWritten_staysIfItIsTheUsers_andGoesIfItWasMadeForThis() {
        provider.canWrite = false
        onDisk.writeText("something of the user's")
        assertEquals(Written.NOTHING, files.write(uri, "secret".toByteArray()))
        assertEquals("something of the user's", onDisk.readText())

        onDisk.writeText("")
        assertEquals(Written.NOTHING, files.write(uri, "secret".toByteArray()))
        assertFalse(onDisk.exists())
    }

    @Test
    fun halfAFile_isDeleted_orTheUserHasToBeTold() {
        // The storage fills up on the way
        shadowOf(resolver).registerOutputStreamSupplier(uri) {
            object : FileOutputStream(onDisk) {
                override fun write(bytes: ByteArray) {
                    super.write(bytes, 0, 3)
                    throw IOException("No space left")
                }
            }
        }
        provider.canDelete = false
        assertEquals(Written.PARTLY, files.write(uri, "secret".toByteArray()))
        assertEquals("sec", onDisk.readText())
        provider.canDelete = true
        assertEquals(Written.NOTHING, files.write(uri, "secret".toByteArray()))
        assertFalse(onDisk.exists())
    }

    @Test
    fun onlyAnEmptyFile_isTidiedAway() {
        onDisk.writeText("something of the user's")
        files.deleteIfEmpty(uri)
        assertEquals("something of the user's", onDisk.readText())

        onDisk.writeText("")
        files.deleteIfEmpty(uri)
        assertFalse(onDisk.exists())

        // Gone already, or it can't be deleted: no crash
        files.deleteIfEmpty(uri)
        onDisk.writeText("")
        provider.canDelete = false
        files.deleteIfEmpty(uri)
        assertTrue(onDisk.exists())
    }

    private companion object {
        const val AUTHORITY = "files.example"
    }
}
