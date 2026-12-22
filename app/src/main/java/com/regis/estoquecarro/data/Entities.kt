package com.regis.estoquecarro.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class SortMode { CUSTOM, ALPHA }

object MovementType {
    const val LOAD = "LOAD"
    const val RESTOCK = "RESTOCK"
    const val SALE = "SALE"
    const val REFUND = "REFUND"
    const val ADJUST = "ADJUST"
    const val WEIGH = "WEIGH"
    val all = setOf(LOAD, RESTOCK, SALE, REFUND, ADJUST, WEIGH)

    fun label(type: String) = when (type) {
        LOAD -> "Carga"
        RESTOCK -> "Reposição"
        SALE -> "Venda"
        REFUND -> "Estorno"
        ADJUST -> "Ajuste manual"
        WEIGH -> "Correção de pesagem"
        else -> type
    }
}

object OrderStatus {
    const val ACTIVE = "ACTIVE"
    const val CANCELLED = "CANCELLED"
    const val NO_CUSTOMER = "Cliente não informado"
    fun label(s: String) = if (s == CANCELLED) "Cancelado" else "Realizado"
}

object Settings {
    const val SORT_MODE = "sort_mode"
}

/** Quantidades em milésimos da unidade do produto. [photoFile] é só o nome do arquivo em filesDir/photos. */
@Entity(tableName = "products", indices = [Index("sortOrder"), Index("name")])
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val unit: String,
    val allowsDecimal: Boolean,
    val photoFile: String?,
    val stockMilli: Long = 0,
    val minStockMilli: Long = 0,
    val sortOrder: Int,
    val createdAt: Long,
    val archived: Boolean = false,
)

@Entity(
    tableName = "orders",
    indices = [Index("createdAt"), Index(value = ["token"], unique = true)],
)
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val token: String,
    val createdAt: Long,
    val status: String,
    val cancelledAt: Long? = null,
    val customerName: String? = null,
    /** true nos pedidos criados com a pesagem real; pedidos antigos ficam false e nunca são alterados. */
    @ColumnInfo(defaultValue = "0") val requiresWeighing: Boolean = false,
)

@Entity(
    tableName = "order_items",
    foreignKeys = [
        ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["orderId"]),
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["productId"]),
    ],
    indices = [Index("orderId"), Index("productId")],
)
data class OrderItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val productId: Long,
    val productName: String,
    val unit: String,
    val qtyMilli: Long,
    /** Saída real pesada (null = ainda não pesado). qtyMilli (solicitado) nunca é alterado. */
    val weighedMilli: Long? = null,
    val weighedAt: Long? = null,
)

/** Uma operação de Carga ou Reposição (cabeçalho). Os itens ficam nas movimentações. */
@Entity(
    tableName = "batches",
    indices = [Index(value = ["token"], unique = true), Index("createdAt")],
)
data class BatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val token: String,
    val kind: String, // LOAD | RESTOCK
    val mode: String?, // ADD | ADJUST | REPLACE (só para carga)
    val createdAt: Long,
)

@Entity(
    tableName = "movements",
    foreignKeys = [ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["productId"])],
    indices = [Index("productId"), Index("orderId"), Index("batchId"), Index("createdAt")],
)
data class MovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val productName: String,
    val type: String,
    val deltaMilli: Long,
    val unit: String,
    val beforeMilli: Long,
    val afterMilli: Long,
    val createdAt: Long,
    val orderId: Long? = null,
    val batchId: Long? = null,
    val note: String? = null,
)

/** Auditoria: cada pesagem/correção (saída anterior, nova, diferença aplicada ao estoque). */
@Entity(
    tableName = "weighing_logs",
    foreignKeys = [
        ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["orderId"]),
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["productId"]),
    ],
    indices = [Index("orderId"), Index("productId")],
)
data class WeighingLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val productId: Long,
    val productName: String,
    val unit: String,
    val requestedMilli: Long,
    val previousMilli: Long,
    val newMilli: Long,
    val stockDeltaMilli: Long,
    val createdAt: Long,
)

@Entity(tableName = "order_drafts")
data class OrderDraftEntity(
    @PrimaryKey val id: Int = 1,
    val token: String,
    val customerName: String,
    /** JSON object productId -> texto digitado; mantém inclusive valores ainda não confirmados. */
    val inputsJson: String,
    val updatedAt: Long,
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val settingKey: String,
    val settingValue: String,
)

data class OrderWithItems(
    @Embedded val order: OrderEntity,
    @Relation(parentColumn = "id", entityColumn = "orderId") val items: List<OrderItemEntity>,
)
