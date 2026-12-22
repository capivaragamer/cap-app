package com.regis.estoquecarro.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StockDao {
    // ---- produtos
    @Query("SELECT * FROM products WHERE archived = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeActiveProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products")
    fun observeAllProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    fun observeProduct(id: Long): Flow<ProductEntity?>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun product(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE id IN (:ids)")
    suspend fun productsByIds(ids: List<Long>): List<ProductEntity>

    @Query("SELECT * FROM products WHERE archived = 0 ORDER BY sortOrder ASC, id ASC")
    suspend fun activeProducts(): List<ProductEntity>

    @Insert
    suspend fun insertProduct(p: ProductEntity): Long

    @Update
    suspend fun updateProduct(p: ProductEntity)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProduct(id: Long)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM products")
    suspend fun maxSortOrder(): Int

    @Query("UPDATE products SET sortOrder = :order WHERE id = :id")
    suspend fun setSortOrder(id: Long, order: Int)

    @Query("UPDATE products SET stockMilli = :stock WHERE id = :id")
    suspend fun setStock(id: Long, stock: Long)

    @Query("SELECT COUNT(*) FROM movements WHERE productId = :id")
    suspend fun movementCount(id: Long): Int

    // ---- pedidos
    @Insert
    suspend fun insertOrder(o: OrderEntity): Long

    @Insert
    suspend fun insertOrderItems(items: List<OrderItemEntity>)

    @Insert
    suspend fun insertOrderItem(item: OrderItemEntity): Long

    @Update
    suspend fun updateOrderItem(item: OrderItemEntity)

    @Query("DELETE FROM order_items WHERE id = :itemId")
    suspend fun deleteOrderItem(itemId: Long)

    @Query("UPDATE orders SET customerName = :name, requiresWeighing = 1 WHERE id = :orderId")
    suspend fun updateOrderCustomer(orderId: Long, name: String?)

    @Query("UPDATE orders SET status = :status, cancelledAt = :at WHERE id = :id")
    suspend fun setOrderStatus(id: Long, status: String, at: Long?)

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun order(id: Long): OrderEntity?

    @Query("SELECT id FROM orders WHERE token = :token")
    suspend fun orderIdByToken(token: String): Long?

    @Query("SELECT * FROM order_items WHERE orderId = :orderId")
    suspend fun itemsOf(orderId: Long): List<OrderItemEntity>

    @Transaction
    @Query("SELECT * FROM orders ORDER BY id DESC")
    fun observeOrders(): Flow<List<OrderWithItems>>

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :id")
    fun observeOrder(id: Long): Flow<OrderWithItems?>

    // ---- cargas / reposições
    @Insert
    suspend fun insertBatch(b: BatchEntity): Long

    @Query("SELECT id FROM batches WHERE token = :token")
    suspend fun batchIdByToken(token: String): Long?

    @Query("SELECT * FROM batches ORDER BY id DESC")
    fun observeBatches(): Flow<List<BatchEntity>>

    // ---- movimentações
    @Insert
    suspend fun insertMovements(m: List<MovementEntity>)

    @Query("SELECT * FROM movements WHERE productId = :id ORDER BY id DESC")
    fun observeMovementsOf(id: Long): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements ORDER BY id DESC")
    fun observeAllMovements(): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE productId = :id ORDER BY id DESC")
    suspend fun movementsOf(id: Long): List<MovementEntity>

    @Query("SELECT * FROM movements ORDER BY id ASC")
    suspend fun allMovements(): List<MovementEntity>

    // ---- rascunho persistente do pedido em andamento
    @Query("SELECT * FROM order_drafts WHERE id = 1")
    suspend fun orderDraft(): OrderDraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOrderDraft(draft: OrderDraftEntity)

    @Query("DELETE FROM order_drafts WHERE id = 1")
    suspend fun deleteOrderDraft()

    // ---- configurações
    @Query("SELECT settingValue FROM settings WHERE settingKey = :key")
    fun observeSetting(key: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSetting(s: SettingEntity)

    // ---- backup (leitura e substituição completas)
    @Query("SELECT * FROM products ORDER BY id ASC")
    suspend fun allProducts(): List<ProductEntity>

    @Query("SELECT * FROM orders ORDER BY id ASC")
    suspend fun allOrders(): List<OrderEntity>

    @Query("SELECT * FROM order_items ORDER BY id ASC")
    suspend fun allOrderItems(): List<OrderItemEntity>

    @Query("SELECT * FROM batches ORDER BY id ASC")
    suspend fun allBatches(): List<BatchEntity>

    @Query("SELECT * FROM settings")
    suspend fun allSettings(): List<SettingEntity>

    @Query("DELETE FROM movements") suspend fun deleteAllMovements()
    @Query("DELETE FROM order_items") suspend fun deleteAllOrderItems()
    @Query("DELETE FROM orders") suspend fun deleteAllOrders()
    @Query("DELETE FROM batches") suspend fun deleteAllBatches()
    @Query("DELETE FROM products") suspend fun deleteAllProducts()
    @Query("DELETE FROM settings") suspend fun deleteAllSettings()

    @Insert suspend fun insertProducts(l: List<ProductEntity>)
    @Insert suspend fun insertOrders(l: List<OrderEntity>)
    @Insert suspend fun insertBatches(l: List<BatchEntity>)
    @Insert suspend fun insertSettings(l: List<SettingEntity>)

    // ---- pesagem real
    @Query("UPDATE order_items SET weighedMilli = :weighed, weighedAt = :at WHERE id = :itemId")
    suspend fun setItemWeighed(itemId: Long, weighed: Long, at: Long)

    @Insert
    suspend fun insertWeighingLog(l: WeighingLogEntity)

    @Query("SELECT * FROM weighing_logs WHERE orderId = :orderId ORDER BY id DESC")
    fun observeLogsOf(orderId: Long): Flow<List<WeighingLogEntity>>

    @Query("SELECT * FROM weighing_logs ORDER BY id ASC")
    suspend fun allWeighingLogs(): List<WeighingLogEntity>

    @Query("DELETE FROM weighing_logs") suspend fun deleteAllWeighingLogs()
    @Insert suspend fun insertWeighingLogs(l: List<WeighingLogEntity>)
}
