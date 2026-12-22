package com.regis.estoquecarro

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.regis.estoquecarro.backup.BackupManager
import com.regis.estoquecarro.core.LoadMode
import com.regis.estoquecarro.core.StockException
import com.regis.estoquecarro.data.AppDatabase
import com.regis.estoquecarro.data.MovementType
import com.regis.estoquecarro.data.OrderEntity
import com.regis.estoquecarro.data.OrderItemEntity
import com.regis.estoquecarro.data.OrderDraftEntity
import com.regis.estoquecarro.data.OrderStatus
import com.regis.estoquecarro.data.PhotoStore
import com.regis.estoquecarro.data.StockRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Pesagem real: roda em emulador/celular (connectedDebugAndroidTest). Room real, em memória. */
@RunWith(AndroidJUnit4::class)
class WeighingRepositoryTest {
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
    private suspend fun prod(name: String, unit: String = "kg", dec: Boolean = true, stock: Long): Long {
        val id = repo.createProduct(name, unit, dec, null, 0)
        repo.load(tok(), mapOf(id to stock), LoadMode.ADD)
        return id
    }
    private suspend fun stock(id: Long) = dao.product(id)!!.stockMilli
    private inline fun <reified T : Throwable> fails(block: () -> Unit) {
        try { block() } catch (e: Throwable) { if (e is T) return; throw e }
        fail("esperava ${T::class.simpleName}")
    }

    @Test fun heavierThenLighterThenCorrections() = runBlocking<Unit> {
        val q = prod("Queijo", stock = 20_000)
        val o = repo.placeOrder(tok(), mapOf(q to 2_000L), "João Silva")
        assertEquals(18_000L, stock(q))
        assertEquals(1, repo.saveWeighings(o, mapOf(q to 2_180L)))
        assertEquals(17_820L, stock(q))
        repo.saveWeighings(o, mapOf(q to 2_200L)); assertEquals(17_800L, stock(q))
        repo.saveWeighings(o, mapOf(q to 2_150L)); assertEquals(17_850L, stock(q))
        val logs = dao.observeLogsOf(o).let { it.first() }
        assertEquals(3, logs.size)
        val first = logs.last()
        assertEquals(2_000L, first.previousMilli); assertEquals(2_180L, first.newMilli); assertEquals(-180L, first.stockDeltaMilli)
        assertEquals(3, dao.movementsOf(q).count { it.type == MovementType.WEIGH })
        assertEquals(2_000L, dao.itemsOf(o).single().qtyMilli) // solicitado nunca muda
    }

    @Test fun lighterReturnsAndEqualDoesNothing() = runBlocking<Unit> {
        val q = prod("Queijo", stock = 20_000); val p = prod("Presunto", stock = 20_000)
        val o = repo.placeOrder(tok(), linkedMapOf(q to 2_000L, p to 1_000L))
        repo.saveWeighings(o, mapOf(q to 1_850L)); assertEquals(18_150L, stock(q))
        repo.saveWeighings(o, mapOf(p to 1_000L)); assertEquals(19_000L, stock(p))
        assertEquals(0, dao.movementsOf(p).count { it.type == MovementType.WEIGH }) // igual: sem correção
        assertEquals(1_000L, dao.itemsOf(o).first { it.productId == p }.weighedMilli) // mas fica marcado como pesado
    }

    @Test fun partialWeighingKeepsValuesAndResaveIsRefused() = runBlocking<Unit> {
        val a = prod("A", stock = 10_000); val b = prod("B", stock = 10_000); val c = prod("C", stock = 10_000)
        val o = repo.placeOrder(tok(), linkedMapOf(a to 1_000L, b to 1_000L, c to 1_000L))
        repo.saveWeighings(o, linkedMapOf(a to 1_100L, b to 900L))
        val items = dao.itemsOf(o)
        assertEquals(2, items.count { it.weighedMilli != null })
        assertNull(items.first { it.productId == c }.weighedMilli)
        fails<StockException.Empty> { runBlocking { repo.saveWeighings(o, linkedMapOf(a to 1_100L, b to 900L)) } } // sem duplicar
        assertEquals(8_900L, stock(a)); assertEquals(9_100L, stock(b)); assertEquals(9_000L, stock(c))
    }

    @Test fun neverNegativeAndAtomic() = runBlocking<Unit> {
        val a = prod("A", stock = 2_000); val b = prod("B", stock = 5_000)
        val o = repo.placeOrder(tok(), linkedMapOf(a to 2_000L, b to 1_000L))
        fails<StockException.Insufficient> { runBlocking { repo.saveWeighings(o, linkedMapOf(b to 1_500L, a to 2_180L)) } }
        assertEquals(0L, stock(a)); assertEquals(4_000L, stock(b))                 // nada mudou
        assertTrue(dao.itemsOf(o).all { it.weighedMilli == null })
        assertEquals(0, dao.movementsOf(a).count { it.type == MovementType.WEIGH })
    }

    @Test fun unitProductsRejectFractions() = runBlocking<Unit> {
        val u = prod("Ovos", "un", false, 20_000)
        val o = repo.placeOrder(tok(), mapOf(u to 3_000L))
        fails<StockException.Invalid> { runBlocking { repo.saveWeighings(o, mapOf(u to 2_500L)) } }
        repo.saveWeighings(o, mapOf(u to 2_000L)); assertEquals(18_000L, stock(u))
    }

    @Test fun cancelUsesRealWeightOrRequestedWhenNotWeighed() = runBlocking<Unit> {
        val q = prod("Queijo", stock = 20_000); val p = prod("Presunto", stock = 20_000)
        val o = repo.placeOrder(tok(), linkedMapOf(q to 2_000L, p to 1_000L))
        repo.saveWeighings(o, mapOf(q to 2_180L))     // queijo 17,820; presunto 19
        repo.cancelOrder(o)
        assertEquals(20_000L, stock(q)); assertEquals(20_000L, stock(p))
        fails<StockException.AlreadyCancelled> { runBlocking { repo.cancelOrder(o) } }
        assertEquals(20_000L, stock(q))
        assertEquals(OrderStatus.CANCELLED, dao.order(o)!!.status)
    }

    @Test fun cancelFullyWeighedAndNotWeighed() = runBlocking<Unit> {
        val q = prod("Queijo", stock = 20_000)
        val o1 = repo.placeOrder(tok(), mapOf(q to 2_000L)); repo.saveWeighings(o1, mapOf(q to 1_850L))
        repo.cancelOrder(o1); assertEquals(20_000L, stock(q))
        val o2 = repo.placeOrder(tok(), mapOf(q to 3_000L)); repo.cancelOrder(o2); assertEquals(20_000L, stock(q))
    }

    @Test fun oldAndCancelledOrdersCannotBeWeighed() = runBlocking<Unit> {
        val q = prod("Queijo", stock = 10_000)
        val oldId = dao.insertOrder(OrderEntity(token = tok(), createdAt = 1L, status = OrderStatus.ACTIVE, requiresWeighing = false))
        dao.insertOrderItems(listOf(OrderItemEntity(orderId = oldId, productId = q, productName = "Queijo", unit = "kg", qtyMilli = 1_000)))
        fails<StockException.Invalid> { runBlocking { repo.saveWeighings(oldId, mapOf(q to 1_500L)) } }
        assertEquals(10_000L, stock(q))
        val o = repo.placeOrder(tok(), mapOf(q to 1_000L)); repo.cancelOrder(o)
        fails<StockException.Invalid> { runBlocking { repo.saveWeighings(o, mapOf(q to 1_500L)) } }
    }

    @Test fun orderDraftSurvivesDatabaseCloseAndReopen() = runBlocking<Unit> {
        val name = "draft-persistence-${UUID.randomUUID()}.db"
        val first = AppDatabase.build(ctx, name)
        first.dao().saveOrderDraft(
            OrderDraftEntity(token = "persistent-token", customerName = "Cliente em atendimento",
                inputsJson = "{\"7\":\"3,250\"}", updatedAt = 999L)
        )
        first.close()

        val reopened = AppDatabase.build(ctx, name)
        val draft = reopened.dao().orderDraft()!!
        assertEquals("persistent-token", draft.token)
        assertEquals("Cliente em atendimento", draft.customerName)
        assertTrue(draft.inputsJson.contains("3,250"))
        reopened.close()
        ctx.deleteDatabase(name)
    }

    @Test fun pendingOrderMustBeWeighedBeforeHistoryEdit() = runBlocking<Unit> {
        val q = prod("Queijo", stock = 10_000)
        val order = repo.placeOrder(tok(), mapOf(q to 1_000L))
        fails<StockException.Invalid> {
            runBlocking { repo.editFinalizedOrder(order, "Cliente", mapOf(q to (1_000L to 1_000L))) }
        }
        assertNull(dao.itemsOf(order).single().weighedMilli)
        assertEquals(9_000L, stock(q))
    }

    @Test fun editingFinalizedOrderAdjustsOnlyTheDifference() = runBlocking<Unit> {
        val q = prod("Queijo", stock = 20_000)
        val p = prod("Presunto", stock = 10_000)
        val order = repo.placeOrder(tok(), linkedMapOf(q to 2_000L), "Cliente")
        repo.saveWeighings(order, mapOf(q to 2_200L))
        assertEquals(17_800L, stock(q))

        repo.editFinalizedOrder(order, "Cliente atualizado", linkedMapOf(
            q to (2_500L to 1_800L),
            p to (1_000L to 700L),
        ))
        assertEquals(18_200L, stock(q))
        assertEquals(9_300L, stock(p))
        assertEquals("Cliente atualizado", dao.order(order)!!.customerName)
        assertEquals(2, dao.itemsOf(order).size)

        repo.editFinalizedOrder(order, "Cliente atualizado", mapOf(q to (2_500L to 2_000L)))
        assertEquals(18_000L, stock(q))
        assertEquals(10_000L, stock(p))
        assertEquals(1, dao.itemsOf(order).size)
        assertEquals(3, dao.movementsOf(q).count { it.type == MovementType.WEIGH })
    }

    @Test fun backupKeepsWeighingsAndAudit() = runBlocking<Unit> {
        val photos = PhotoStore(ctx)
        val q = prod("Queijo", stock = 20_000)
        val o = repo.placeOrder(tok(), mapOf(q to 2_000L), "Maria")
        repo.saveWeighings(o, mapOf(q to 2_180L))
        dao.saveOrderDraft(OrderDraftEntity(token = "draft-token", customerName = "Rascunho", inputsJson = "{\"1\":\"2,5\"}", updatedAt = 123L))
        val mgr = BackupManager(ctx, db, photos)
        val f = File(ctx.cacheDir, "bk-weigh.zip")
        mgr.export(Uri.fromFile(f))
        repo.saveWeighings(o, mapOf(q to 2_500L))            // muda depois do backup
        mgr.restore(mgr.inspect(Uri.fromFile(f)))
        assertEquals(17_820L, stock(q))
        assertEquals(2_180L, dao.itemsOf(o).single().weighedMilli)
        assertEquals("Maria", dao.order(o)!!.customerName)
        assertEquals(1, dao.allWeighingLogs().size)
        assertEquals("draft-token", dao.orderDraft()!!.token)
        assertEquals("Rascunho", dao.orderDraft()!!.customerName)
    }
}
