package com.regis.estoquecarro.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.regis.estoquecarro.data.AppDatabase
import com.regis.estoquecarro.data.BatchEntity
import com.regis.estoquecarro.data.MovementEntity
import com.regis.estoquecarro.data.MovementType
import com.regis.estoquecarro.data.OrderEntity
import com.regis.estoquecarro.data.OrderItemEntity
import com.regis.estoquecarro.data.OrderDraftEntity
import com.regis.estoquecarro.data.OrderStatus
import com.regis.estoquecarro.data.PhotoStore
import com.regis.estoquecarro.data.ProductEntity
import com.regis.estoquecarro.data.SettingEntity
import com.regis.estoquecarro.data.WeighingLogEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class BackupException(message: String) : Exception(message)

data class BackupData(
    val products: List<ProductEntity>,
    val orders: List<OrderEntity>,
    val items: List<OrderItemEntity>,
    val batches: List<BatchEntity>,
    val movements: List<MovementEntity>,
    val settings: List<SettingEntity>,
    val weighingLogs: List<WeighingLogEntity> = emptyList(),
    val orderDraft: OrderDraftEntity? = null,
)

class BackupPreview internal constructor(
    internal val file: File,
    val createdAt: Long,
    val counts: Map<String, Int>,
    internal val data: BackupData,
)

/**
 * Backup = um .zip com manifest.json (versão + SHA-256 dos dados), data.json e arquivos de fotos.
 * Restaurar SUBSTITUI todos os dados atuais, depois de validar o arquivo por inteiro.
 */
class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val photos: PhotoStore,
) {
    private val dao = db.dao()

    private fun sha256(b: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    suspend fun export(dest: Uri): Map<String, Int> = withContext(Dispatchers.IO) {
        val data = db.withTransaction {
            BackupData(
                dao.allProducts(), dao.allOrders(), dao.allOrderItems(),
                dao.allBatches(), dao.allMovements(), dao.allSettings(), dao.allWeighingLogs(), dao.orderDraft(),
            )
        }.let { d ->
            d.copy(products = d.products.map {
                if (it.photoFile != null && !photos.file(it.photoFile).exists()) it.copy(photoFile = null) else it
            })
        }
        val counts = counts(data)
        val dataBytes = BackupJson.encode(data).toByteArray(Charsets.UTF_8)
        val manifest = JSONObject()
            .put("app", APP_ID).put("schema", SCHEMA).put("createdAt", System.currentTimeMillis())
            .put("dataSha256", sha256(dataBytes))
            .put("counts", JSONObject().also { o -> counts.forEach { (k, v) -> o.put(k, v) } })
        val out = context.contentResolver.openOutputStream(dest, "wt")
            ?: throw BackupException("Não foi possível criar o arquivo de backup.")
        out.use { raw ->
            ZipOutputStream(BufferedOutputStream(raw)).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("data.json"))
                zip.write(dataBytes)
                zip.closeEntry()
                data.products.mapNotNull { it.photoFile }.distinct().forEach { name ->
                    zip.putNextEntry(ZipEntry("photos/$name"))
                    photos.file(name).inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        counts
    }

    private fun counts(d: BackupData) = linkedMapOf(
        "produtos" to d.products.size,
        "pedidos" to d.orders.size,
        "itens de pedidos" to d.items.size,
        "cargas e reposições" to d.batches.size,
        "movimentações" to d.movements.size,
        "fotos" to d.products.count { it.photoFile != null },
        "pesagens" to d.weighingLogs.size,
        "rascunho de pedido" to if (d.orderDraft == null) 0 else 1,
    )

    /** Lê e valida o arquivo SEM alterar nada. Lança [BackupException] se houver qualquer problema. */
    suspend fun inspect(src: Uri): BackupPreview = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "restore.zip")
        tmp.delete()
        try {
            val input = context.contentResolver.openInputStream(src)
                ?: throw BackupException("Não foi possível abrir o arquivo escolhido.")
            input.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
            readAndValidate(tmp)
        } catch (e: BackupException) {
            tmp.delete(); throw e
        } catch (e: Exception) {
            tmp.delete()
            throw BackupException("Arquivo inválido ou corrompido: ${e.message ?: e::class.simpleName}")
        }
    }

    private fun readAndValidate(file: File): BackupPreview {
        val zf = try { ZipFile(file) } catch (e: Exception) {
            throw BackupException("O arquivo não é um backup válido (não abriu como .zip).")
        }
        zf.use {
            val manifestEntry = zf.getEntry("manifest.json") ?: throw BackupException("Backup sem manifest.json.")
            val dataEntry = zf.getEntry("data.json") ?: throw BackupException("Backup sem data.json.")
            val manifest = JSONObject(zf.getInputStream(manifestEntry).use { String(it.readBytes(), Charsets.UTF_8) })
            if (manifest.optString("app") != APP_ID) throw BackupException("Este arquivo não é um backup do Estoque do Carro.")
            if (manifest.optInt("schema", -1) !in 1..SCHEMA) {
                throw BackupException("Versão de backup não suportada (${manifest.opt("schema")}).")
            }
            val dataBytes = zf.getInputStream(dataEntry).use { it.readBytes() }
            if (sha256(dataBytes) != manifest.optString("dataSha256")) {
                throw BackupException("Backup corrompido: a verificação de integridade falhou.")
            }
            val data = BackupJson.decode(String(dataBytes, Charsets.UTF_8))
            val zipPhotos = zf.entries().asSequence()
                .filter { it.name.startsWith("photos/") && !it.isDirectory }
                .map { it.name.removePrefix("photos/") }.toSet()
            validate(data, zipPhotos)
            return BackupPreview(file, manifest.optLong("createdAt"), counts(data), data)
        }
    }

    private fun validate(d: BackupData, zipPhotos: Set<String>) {
        fun fail(msg: String): Nothing = throw BackupException("Backup inconsistente: $msg")
        if (d.products.map { it.id }.toSet().size != d.products.size) fail("produtos com id repetido")
        if (d.orders.map { it.id }.toSet().size != d.orders.size) fail("pedidos com id repetido")
        if (d.movements.map { it.id }.toSet().size != d.movements.size) fail("movimentações com id repetido")
        val productIds = d.products.map { it.id }.toSet()
        val orderIds = d.orders.map { it.id }.toSet()
        val batchIds = d.batches.map { it.id }.toSet()
        d.products.forEach {
            if (it.name.isBlank() || it.unit.isBlank()) fail("produto sem nome ou unidade")
            if (it.stockMilli < 0 || it.minStockMilli < 0) fail("produto \"${it.name}\" com quantidade negativa")
            val ph = it.photoFile
            if (ph != null) {
                if (!SAFE_NAME.matches(ph)) fail("nome de foto inválido")
                if (ph !in zipPhotos) fail("foto de \"${it.name}\" ausente no arquivo")
            }
        }
        d.orders.forEach {
            if (it.status != OrderStatus.ACTIVE && it.status != OrderStatus.CANCELLED) fail("pedido #${it.id} com status inválido")
        }
        d.items.forEach {
            if (it.orderId !in orderIds) fail("item aponta para pedido inexistente")
            if (it.productId !in productIds) fail("item aponta para produto inexistente")
            if (it.qtyMilli <= 0) fail("item com quantidade inválida")
            if (it.weighedMilli != null && it.weighedMilli < 0) fail("item com pesagem inválida")
        }
        d.weighingLogs.forEach {
            if (it.orderId !in orderIds) fail("pesagem aponta para pedido inexistente")
            if (it.productId !in productIds) fail("pesagem aponta para produto inexistente")
            if (it.newMilli < 0 || it.previousMilli < 0) fail("pesagem com quantidade negativa")
            if (it.previousMilli - it.newMilli != it.stockDeltaMilli) fail("pesagem com conta errada")
        }
        d.movements.forEach {
            if (it.productId !in productIds) fail("movimentação aponta para produto inexistente")
            if (it.type !in MovementType.all) fail("movimentação com tipo desconhecido")
            if (it.orderId != null && it.orderId !in orderIds) fail("movimentação aponta para pedido inexistente")
            if (it.batchId != null && it.batchId !in batchIds) fail("movimentação aponta para carga inexistente")
            if (it.afterMilli < 0 || it.beforeMilli < 0) fail("movimentação com estoque negativo")
            if (it.afterMilli - it.beforeMilli != it.deltaMilli) fail("movimentação com conta errada")
        }
    }

    /** Substitui TODOS os dados atuais. Se algo falhar antes do fim, nada é alterado. */
    suspend fun restore(preview: BackupPreview) = withContext(Dispatchers.IO) {
        val tmpPhotos = File(context.filesDir, "photos_restore")
        tmpPhotos.deleteRecursively()
        tmpPhotos.mkdirs()
        try {
            ZipFile(preview.file).use { zf ->
                zf.entries().asSequence().filter { it.name.startsWith("photos/") && !it.isDirectory }.forEach { e ->
                    val name = e.name.removePrefix("photos/")
                    if (!SAFE_NAME.matches(name)) throw BackupException("Nome de foto inválido no backup.")
                    zf.getInputStream(e).use { ins -> File(tmpPhotos, name).outputStream().use { ins.copyTo(it) } }
                }
            }
            val d = preview.data
            db.withTransaction {
                dao.deleteAllWeighingLogs(); dao.deleteAllMovements(); dao.deleteAllOrderItems(); dao.deleteAllOrders()
                dao.deleteAllBatches(); dao.deleteAllProducts(); dao.deleteAllSettings(); dao.deleteOrderDraft()
                dao.insertProducts(d.products); dao.insertOrders(d.orders)
                dao.insertOrderItems(d.items); dao.insertBatches(d.batches)
                dao.insertMovements(d.movements); dao.insertSettings(d.settings)
                dao.insertWeighingLogs(d.weighingLogs)
                d.orderDraft?.let { dao.saveOrderDraft(it) }
            }
        } catch (e: Exception) {
            tmpPhotos.deleteRecursively()
            throw if (e is BackupException) e
            else BackupException("Falha ao restaurar (${e.message}). Seus dados atuais não foram alterados.")
        }
        photos.dir.deleteRecursively()
        if (!tmpPhotos.renameTo(photos.dir)) {
            tmpPhotos.copyRecursively(photos.dir, overwrite = true)
            tmpPhotos.deleteRecursively()
        }
        photos.ensureDir()
        preview.file.delete()
    }

    companion object {
        const val APP_ID = "estoque-carro"
        const val SCHEMA = 4
        private val SAFE_NAME = Regex("^[A-Za-z0-9._-]+$")
    }
}

internal object BackupJson {
    private fun JSONObject.longOrNull(k: String): Long? = if (!has(k) || isNull(k)) null else getLong(k)
    private fun JSONObject.stringOrNull(k: String): String? = if (!has(k) || isNull(k)) null else getString(k)
    private fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> =
        (0 until length()).map { f(getJSONObject(it)) }

    fun encode(d: BackupData): String {
        val root = JSONObject()
        root.put("products", JSONArray().also { a -> d.products.forEach { a.put(JSONObject()
            .put("id", it.id).put("name", it.name).put("unit", it.unit).put("allowsDecimal", it.allowsDecimal)
            .put("photoFile", it.photoFile ?: JSONObject.NULL).put("stockMilli", it.stockMilli)
            .put("minStockMilli", it.minStockMilli).put("sortOrder", it.sortOrder)
            .put("createdAt", it.createdAt).put("archived", it.archived)) } })
        root.put("orders", JSONArray().also { a -> d.orders.forEach { a.put(JSONObject()
            .put("id", it.id).put("token", it.token).put("createdAt", it.createdAt).put("status", it.status)
            .put("cancelledAt", it.cancelledAt ?: JSONObject.NULL)
            .put("customerName", it.customerName ?: JSONObject.NULL).put("requiresWeighing", it.requiresWeighing)) } })
        root.put("items", JSONArray().also { a -> d.items.forEach { a.put(JSONObject()
            .put("id", it.id).put("orderId", it.orderId).put("productId", it.productId)
            .put("productName", it.productName).put("unit", it.unit).put("qtyMilli", it.qtyMilli)
            .put("weighedMilli", it.weighedMilli ?: JSONObject.NULL).put("weighedAt", it.weighedAt ?: JSONObject.NULL)) } })
        root.put("batches", JSONArray().also { a -> d.batches.forEach { a.put(JSONObject()
            .put("id", it.id).put("token", it.token).put("kind", it.kind)
            .put("mode", it.mode ?: JSONObject.NULL).put("createdAt", it.createdAt)) } })
        root.put("movements", JSONArray().also { a -> d.movements.forEach { a.put(JSONObject()
            .put("id", it.id).put("productId", it.productId).put("productName", it.productName)
            .put("type", it.type).put("deltaMilli", it.deltaMilli).put("unit", it.unit)
            .put("beforeMilli", it.beforeMilli).put("afterMilli", it.afterMilli).put("createdAt", it.createdAt)
            .put("orderId", it.orderId ?: JSONObject.NULL).put("batchId", it.batchId ?: JSONObject.NULL)
            .put("note", it.note ?: JSONObject.NULL)) } })
        root.put("settings", JSONArray().also { a -> d.settings.forEach { a.put(JSONObject()
            .put("key", it.settingKey).put("value", it.settingValue)) } })
        root.put("weighingLogs", JSONArray().also { a -> d.weighingLogs.forEach { a.put(JSONObject()
            .put("id", it.id).put("orderId", it.orderId).put("productId", it.productId)
            .put("productName", it.productName).put("unit", it.unit).put("requestedMilli", it.requestedMilli)
            .put("previousMilli", it.previousMilli).put("newMilli", it.newMilli)
            .put("stockDeltaMilli", it.stockDeltaMilli).put("createdAt", it.createdAt)) } })
        root.put("orderDraft", d.orderDraft?.let {
            JSONObject().put("id", it.id).put("token", it.token).put("customerName", it.customerName)
                .put("inputsJson", it.inputsJson).put("updatedAt", it.updatedAt)
        } ?: JSONObject.NULL)
        return root.toString()
    }

    fun decode(text: String): BackupData {
        val r = JSONObject(text)
        return BackupData(
            products = r.getJSONArray("products").mapObjects {
                ProductEntity(
                    id = it.getLong("id"), name = it.getString("name"), unit = it.getString("unit"),
                    allowsDecimal = it.getBoolean("allowsDecimal"), photoFile = it.stringOrNull("photoFile"),
                    stockMilli = it.getLong("stockMilli"), minStockMilli = it.getLong("minStockMilli"),
                    sortOrder = it.getInt("sortOrder"), createdAt = it.getLong("createdAt"),
                    archived = it.optBoolean("archived", false),
                )
            },
            orders = r.getJSONArray("orders").mapObjects {
                OrderEntity(it.getLong("id"), it.getString("token"), it.getLong("createdAt"),
                    it.getString("status"), it.longOrNull("cancelledAt"), it.stringOrNull("customerName"),
                    it.optBoolean("requiresWeighing", false))
            },
            items = r.getJSONArray("items").mapObjects {
                OrderItemEntity(it.getLong("id"), it.getLong("orderId"), it.getLong("productId"),
                    it.getString("productName"), it.getString("unit"), it.getLong("qtyMilli"),
                    it.longOrNull("weighedMilli"), it.longOrNull("weighedAt"))
            },
            batches = r.getJSONArray("batches").mapObjects {
                BatchEntity(it.getLong("id"), it.getString("token"), it.getString("kind"),
                    it.stringOrNull("mode"), it.getLong("createdAt"))
            },
            movements = r.getJSONArray("movements").mapObjects {
                MovementEntity(
                    id = it.getLong("id"), productId = it.getLong("productId"), productName = it.getString("productName"),
                    type = it.getString("type"), deltaMilli = it.getLong("deltaMilli"), unit = it.getString("unit"),
                    beforeMilli = it.getLong("beforeMilli"), afterMilli = it.getLong("afterMilli"),
                    createdAt = it.getLong("createdAt"), orderId = it.longOrNull("orderId"),
                    batchId = it.longOrNull("batchId"), note = it.stringOrNull("note"),
                )
            },
            settings = r.getJSONArray("settings").mapObjects {
                SettingEntity(it.getString("key"), it.getString("value"))
            },
            weighingLogs = r.optJSONArray("weighingLogs")?.mapObjects {
                WeighingLogEntity(
                    id = it.getLong("id"), orderId = it.getLong("orderId"), productId = it.getLong("productId"),
                    productName = it.getString("productName"), unit = it.getString("unit"),
                    requestedMilli = it.getLong("requestedMilli"), previousMilli = it.getLong("previousMilli"),
                    newMilli = it.getLong("newMilli"), stockDeltaMilli = it.getLong("stockDeltaMilli"),
                    createdAt = it.getLong("createdAt"),
                )
            } ?: emptyList(),
            orderDraft = if (r.has("orderDraft") && !r.isNull("orderDraft")) {
                r.getJSONObject("orderDraft").let {
                    OrderDraftEntity(
                        id = it.getInt("id"), token = it.getString("token"),
                        customerName = it.getString("customerName"), inputsJson = it.getString("inputsJson"),
                        updatedAt = it.getLong("updatedAt"),
                    )
                }
            } else null,
        )
    }
}
