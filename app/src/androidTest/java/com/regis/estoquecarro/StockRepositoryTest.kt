package com.regis.estoquecarro

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.regis.estoquecarro.backup.BackupException
import com.regis.estoquecarro.backup.BackupManager
import com.regis.estoquecarro.backup.BackupJson
import com.regis.estoquecarro.core.LoadMode
import com.regis.estoquecarro.core.StockException
import com.regis.estoquecarro.data.AppDatabase
import com.regis.estoquecarro.data.OrderStatus
import com.regis.estoquecarro.data.PhotoStore
import com.regis.estoquecarro.data.StockRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Roda em emulador/celular (./gradlew connectedDebugAndroidTest). Usa Room real, em memória. */
@RunWith(AndroidJUnit4::class)
class StockRepositoryTest {
    private lateinit var ctx: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: StockRepository
    private val dao get() = db.dao()

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = AppDatabase.inMemory(ctx)
        repo = StockRepository(db)
    }
    @After fun tearDown() { db.close() }

    private fun tok() = UUID.randomUUID().toString()
    private suspend fun prod(name: String, unit: String = "kg", dec: Boolean = true, stock: Long = 0): Long {
        val id = repo.createProduct(name, unit, dec, null, 0)
        if (stock > 0) repo.load(tok(), mapOf(id to stock), LoadMode.ADD)
        return id
    }
    private suspend fun stock(id: Long) = dao.product(id)!!.stockMilli
    private inline fun <reified T : Throwable> fails(block: () -> Unit) {
        try { block() } catch (e: Throwable) { if (e is T) return; throw e }
        fail("esperava ${T::class.simpleName}")
    }

    @Test fun orderDeductsAndRecordsMovements() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 15_000); val b = prod("Ovos", "un", false, 20_000); val c = prod("Feijão", stock = 8_000)
        val id = repo.placeOrder(tok(), linkedMapOf(a to 2_500L, b to 3_000L, c to 1_250L))
        assertEquals(12_500L, stock(a)); assertEquals(17_000L, stock(b)); assertEquals(6_750L, stock(c))
        assertEquals(3, dao.itemsOf(id).size)
        assertEquals(2, dao.movementsOf(a).size) // carga + venda
        assertEquals(15_000L, dao.movementsOf(a).last().afterMilli)
    }

    @Test fun orderIsAtomicWhenOneItemLacksStock() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 10_000); val b = prod("Sal", stock = 1_000)
        fails<StockException.Insufficient> { runBlocking { repo.placeOrder(tok(), linkedMapOf(a to 2_000L, b to 5_000L)) } }
        assertEquals(10_000L, stock(a)); assertEquals(1_000L, stock(b))
        assertTrue(dao.allOrders().isEmpty())
        assertEquals(2, dao.allMovements().size) // só as duas cargas
    }

    @Test fun neverNegative() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 1_000)
        fails<StockException.Insufficient> { runBlocking { repo.placeOrder(tok(), mapOf(a to 1_001L)) } }
        repo.placeOrder(tok(), mapOf(a to 1_000L)); assertEquals(0L, stock(a))
    }

    @Test fun duplicateTokenIsRejected() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 10_000); val t = tok()
        repo.placeOrder(t, mapOf(a to 1_000L))
        fails<StockException.Duplicate> { runBlocking { repo.placeOrder(t, mapOf(a to 1_000L)) } }
        assertEquals(9_000L, stock(a)); assertEquals(1, dao.allOrders().size)
    }

    @Test fun cancelReturnsStockOnceAndKeepsOriginal() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 10_000)
        val id = repo.placeOrder(tok(), mapOf(a to 2_500L))
        repo.cancelOrder(id)
        assertEquals(10_000L, stock(a))
        assertEquals(OrderStatus.CANCELLED, dao.order(id)!!.status)
        assertEquals(1, dao.itemsOf(id).size)
        fails<StockException.AlreadyCancelled> { runBlocking { repo.cancelOrder(id) } }
        assertEquals(10_000L, stock(a))
        assertEquals(3, dao.movementsOf(a).size) // carga, venda, estorno
    }

    @Test fun restockAddsNeverReplaces() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 5_000)
        repo.restock(tok(), mapOf(a to 10_000L)); assertEquals(15_000L, stock(a))
    }

    @Test fun loadModes() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 5_000); val b = prod("Sal", stock = 3_000)
        repo.load(tok(), mapOf(a to 2_000L), LoadMode.ADD); assertEquals(7_000L, stock(a))
        repo.load(tok(), mapOf(a to 4_000L), LoadMode.ADJUST); assertEquals(4_000L, stock(a)); assertEquals(3_000L, stock(b))
        repo.load(tok(), mapOf(a to 9_000L), LoadMode.REPLACE); assertEquals(9_000L, stock(a)); assertEquals(0L, stock(b))
    }

    @Test fun manualAdjustRecordsBeforeAfter() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 5_000)
        repo.adjust(a, 4_200, "quebra")
        val m = dao.movementsOf(a).first()
        assertEquals(5_000L, m.beforeMilli); assertEquals(4_200L, m.afterMilli); assertEquals(-800L, m.deltaMilli); assertEquals("quebra", m.note)
    }

    @Test fun reorderPersists() = runBlocking<Unit> {
        val a = prod("A"); val b = prod("B"); val c = prod("C")
        repo.reorder(listOf(c, a, b))
        assertEquals(listOf(c, a, b), dao.activeProducts().map { it.id })
        repo.setSortMode(com.regis.estoquecarro.data.SortMode.ALPHA)
    }

    @Test fun deleteKeepsHistory() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 1_000)
        fails<StockException.Invalid> { runBlocking { repo.deleteProduct(a) } } // estoque > 0
        repo.adjust(a, 0, null)
        repo.deleteProduct(a)
        assertTrue(dao.activeProducts().isEmpty())
        assertTrue(dao.movementsOf(a).isNotEmpty())
        val n = prod("Novo"); repo.deleteProduct(n)
        assertEquals(null, dao.product(n))
    }

    @Test fun unitChangeConvertsStock() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 1_500)
        repo.updateProduct(a, "Arroz", "g", true, null, 0)
        assertEquals(1_500_000L, stock(a))
    }

    @Test fun backupRoundTripWithPhotos() = runBlocking<Unit> {
        val photos = PhotoStore(ctx)
        val photoName = "teste-${UUID.randomUUID()}.jpg"
        photos.file(photoName).writeBytes(byteArrayOf(1, 2, 3, 4))
        val a = repo.createProduct("Arroz", "kg", true, photoName, 0)
        repo.load(tok(), mapOf(a to 10_000L), LoadMode.ADD)
        val oid = repo.placeOrder(tok(), mapOf(a to 2_500L))
        repo.cancelOrder(oid)
        repo.placeOrder(tok(), mapOf(a to 1_000L))
        repo.reorder(listOf(a))
        val mgr = BackupManager(ctx, db, photos)
        val f = File(ctx.cacheDir, "bk.zip")
        mgr.export(Uri.fromFile(f))
        // muda tudo e restaura
        repo.adjust(a, 1_000, null); photos.file(photoName).delete()
        val preview = mgr.inspect(Uri.fromFile(f))
        mgr.restore(preview)
        assertEquals(9_000L, stock(a))
        assertEquals(2, dao.allOrders().size)
        assertEquals(OrderStatus.CANCELLED, dao.order(oid)!!.status)
        assertTrue(photos.file(photoName).exists())
        assertEquals(listOf<Byte>(1, 2, 3, 4), photos.file(photoName).readBytes().toList())
        photos.file(photoName).delete()
    }

    @Test fun corruptBackupIsRejectedAndNothingChanges() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 1_000)
        val f = File(ctx.cacheDir, "bad.zip"); f.writeBytes(ByteArray(200) { it.toByte() })
        try { BackupManager(ctx, db, PhotoStore(ctx)).inspect(Uri.fromFile(f)); fail("deveria falhar") }
        catch (e: BackupException) { assertFalse(e.message.isNullOrBlank()) }
        assertEquals(1_000L, stock(a))
    }

    @Test fun customerNameIsStoredTrimmedAndOptional() = runBlocking<Unit> {
        val a = prod("Arroz", stock = 10_000)
        val o1 = repo.placeOrder(tok(), mapOf(a to 1_000L), "  João Silva ")
        val o2 = repo.placeOrder(tok(), mapOf(a to 1_000L), "   ")
        val o3 = repo.placeOrder(tok(), mapOf(a to 1_000L))
        assertEquals("João Silva", dao.order(o1)!!.customerName)
        assertEquals(null, dao.order(o2)!!.customerName)
        assertEquals(null, dao.order(o3)!!.customerName)
        repo.cancelOrder(o1)
        assertEquals("João Silva", dao.order(o1)!!.customerName) // nome sobrevive ao estorno
    }
    @Test fun olderBackupWithoutNewFieldsRemainsReadable() {
        val legacyJson = """
            {
              "products": [{
                "id": 1, "name": "Queijo", "unit": "kg", "allowsDecimal": true,
                "photoFile": null, "stockMilli": 5000, "minStockMilli": 0,
                "sortOrder": 0, "createdAt": 1
              }],
              "orders": [{
                "id": 1, "token": "legacy-order", "createdAt": 2, "status": "ACTIVE"
              }],
              "items": [{
                "id": 1, "orderId": 1, "productId": 1,
                "productName": "Queijo", "unit": "kg", "qtyMilli": 1000
              }],
              "batches": [],
              "movements": [],
              "settings": []
            }
        """.trimIndent()

        val data = BackupJson.decode(legacyJson)
        assertFalse(data.products.single().archived)
        assertEquals(null, data.orders.single().customerName)
        assertFalse(data.orders.single().requiresWeighing)
        assertEquals(null, data.items.single().weighedMilli)
        assertEquals(null, data.items.single().weighedAt)
        assertTrue(data.weighingLogs.isEmpty())
    }

}
