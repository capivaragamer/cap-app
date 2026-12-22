package com.regis.estoquecarro.data

import androidx.room.withTransaction
import com.regis.estoquecarro.core.LoadMode
import com.regis.estoquecarro.core.PlannedChange
import com.regis.estoquecarro.core.ProductSnapshot
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.core.StockException
import com.regis.estoquecarro.core.StockPlanner
import com.regis.estoquecarro.core.Units
import com.regis.estoquecarro.core.WeighEntry

enum class DeleteResult { DELETED, ARCHIVED }

/**
 * Toda operação que mexe em estoque roda dentro de UMA transação do Room: ou tudo é
 * gravado (pedido + itens + novo estoque + movimentações) ou nada muda.
 * O [token] de cada operação é único: repetir o mesmo token é recusado (anti-duplicidade).
 */
class StockRepository(
    private val db: AppDatabase,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val dao = db.dao()

    private fun ProductEntity.snap() = ProductSnapshot(id, name, unit, allowsDecimal, stockMilli)

    private suspend fun snapshots(ids: Collection<Long>?, requireActive: Boolean): Map<Long, ProductSnapshot> {
        val list = if (ids == null) dao.activeProducts() else dao.productsByIds(ids.toList())
        return list.filter { !requireActive || !it.archived }.associate { it.id to it.snap() }
    }

    private suspend fun applyChanges(
        changes: List<PlannedChange>,
        snaps: Map<Long, ProductSnapshot>,
        type: String,
        now: Long,
        orderId: Long? = null,
        batchId: Long? = null,
        note: String? = null,
        noteOf: ((PlannedChange) -> String?)? = null,
    ) {
        val moves = changes.map { ch ->
            val p = snaps.getValue(ch.productId)
            dao.setStock(p.id, ch.after)
            MovementEntity(
                productId = p.id, productName = p.name, type = type, deltaMilli = ch.delta,
                unit = p.unit, beforeMilli = ch.before, afterMilli = ch.after, createdAt = now,
                orderId = orderId, batchId = batchId, note = noteOf?.invoke(ch) ?: note,
            )
        }
        dao.insertMovements(moves)
    }

    // ------------------------------------------------------------------ pedidos
    /** items: productId -> quantidade (milésimos). Retorna o número do pedido. */
    suspend fun placeOrder(token: String, items: Map<Long, Long>, customerName: String? = null): Long = db.withTransaction {
        if (dao.orderIdByToken(token) != null) throw StockException.Duplicate()
        val snaps = snapshots(items.keys, requireActive = true)
        val changes = StockPlanner.planSale(snaps, items)
        val now = clock()
        val orderId = dao.insertOrder(OrderEntity(
            token = token, createdAt = now, status = OrderStatus.ACTIVE,
            customerName = customerName?.trim()?.take(80)?.ifEmpty { null },
            requiresWeighing = true,
        ))
        dao.insertOrderItems(changes.map { ch ->
            val p = snaps.getValue(ch.productId)
            OrderItemEntity(orderId = orderId, productId = p.id, productName = p.name, unit = p.unit, qtyMilli = -ch.delta)
        })
        applyChanges(changes, snaps, MovementType.SALE, now, orderId = orderId)
        // A confirmação do pedido e a remoção do rascunho são atômicas: não há rascunho órfão.
        dao.deleteOrderDraft()
        orderId
    }

    suspend fun cancelOrder(orderId: Long): Unit = db.withTransaction {
        val order = dao.order(orderId) ?: throw StockException.NotFound("Pedido #$orderId não encontrado.")
        if (order.status != OrderStatus.ACTIVE) throw StockException.AlreadyCancelled()
        val items = dao.itemsOf(orderId)
        val snaps = snapshots(items.map { it.productId }, requireActive = false)
        // Estorno pela quantidade REALMENTE retirada: pesado -> peso real; não pesado -> o que o pedido descontou.
        val refund = items.associate { it.productId to (it.weighedMilli ?: it.qtyMilli) }.filterValues { it > 0 }
        val changes = if (refund.isEmpty()) emptyList() else StockPlanner.planRefund(snaps, refund)
        val now = clock()
        dao.setOrderStatus(orderId, OrderStatus.CANCELLED, now)
        applyChanges(changes, snaps, MovementType.REFUND, now, orderId = orderId, note = "Estorno do pedido #$orderId")
    }

    /**
     * Salva pesagens de um pedido: productId -> saída real (milésimos). Aplica SÓ a diferença em relação
     * à última saída já aplicada (a solicitada na 1ª pesagem), grava auditoria e movimentações, tudo numa
     * transação. Reenviar valores iguais aos já salvos é recusado (sem correção duplicada).
     * Retorna quantos produtos foram gravados.
     */
    suspend fun saveWeighings(orderId: Long, real: Map<Long, Long>): Int = db.withTransaction {
        val order = dao.order(orderId) ?: throw StockException.NotFound("Pedido #$orderId não encontrado.")
        if (order.status != OrderStatus.ACTIVE) throw StockException.Invalid("Pedido cancelado não pode ser pesado.")
        if (!order.requiresWeighing) throw StockException.Invalid("Este pedido é anterior à pesagem e não pode ser alterado.")
        val items = dao.itemsOf(orderId).associateBy { it.productId }
        val entries = real.map { (pid, newQ) ->
            val item = items[pid] ?: throw StockException.NotFound("Produto não faz parte do pedido #$orderId.")
            WeighEntry(pid, item.weighedMilli ?: item.qtyMilli, newQ)
        }.filter { items.getValue(it.productId).weighedMilli != it.newMilli }
        if (entries.isEmpty()) throw StockException.Empty("Nenhuma pesagem nova para salvar.")

        val snaps = snapshots(entries.map { it.productId }, requireActive = false)
        val changes = StockPlanner.planWeigh(snaps, entries)
        val now = clock()
        for (e in entries) {
            val item = items.getValue(e.productId)
            dao.setItemWeighed(item.id, e.newMilli, now)
            dao.insertWeighingLog(
                WeighingLogEntity(
                    orderId = orderId, productId = e.productId, productName = item.productName, unit = item.unit,
                    requestedMilli = item.qtyMilli, previousMilli = e.previousMilli, newMilli = e.newMilli,
                    stockDeltaMilli = e.previousMilli - e.newMilli, createdAt = now,
                )
            )
        }
        val byProduct = entries.associateBy { it.productId }
        applyChanges(
            changes, snaps, MovementType.WEIGH, now, orderId = orderId,
            noteOf = { ch ->
                val e = byProduct.getValue(ch.productId)
                val u = snaps.getValue(ch.productId).unit
                "Correção de pesagem — Pedido #$orderId: saída ${Quantity.withUnit(e.previousMilli, u)} → ${Quantity.withUnit(e.newMilli, u)}"
            },
        )
        entries.size
    }

    // ------------------------------------------------------------ reposição / carga
    suspend fun restock(token: String, items: Map<Long, Long>): Long = db.withTransaction {
        if (dao.batchIdByToken(token) != null) throw StockException.Duplicate()
        val snaps = snapshots(items.keys, requireActive = true)
        val changes = StockPlanner.planRestock(snaps, items)
        val now = clock()
        val batchId = dao.insertBatch(BatchEntity(token = token, kind = "RESTOCK", mode = null, createdAt = now))
        applyChanges(changes, snaps, MovementType.RESTOCK, now, batchId = batchId)
        batchId
    }

    suspend fun load(token: String, items: Map<Long, Long>, mode: LoadMode): Long = db.withTransaction {
        if (dao.batchIdByToken(token) != null) throw StockException.Duplicate()
        val snaps = if (mode == LoadMode.REPLACE) snapshots(null, true) else snapshots(items.keys, true)
        val changes = StockPlanner.planLoad(snaps, items, mode)
        val now = clock()
        val batchId = dao.insertBatch(BatchEntity(token = token, kind = "LOAD", mode = mode.name, createdAt = now))
        val note = when (mode) {
            LoadMode.ADD -> null
            LoadMode.ADJUST -> "Inventário ajustado na carga"
            LoadMode.REPLACE -> "Estoque substituído na carga"
        }
        applyChanges(changes, snaps, MovementType.LOAD, now, batchId = batchId, note = note)
        batchId
    }

    suspend fun adjust(productId: Long, newQtyMilli: Long, reason: String?): Unit = db.withTransaction {
        val p = dao.product(productId) ?: throw StockException.NotFound("Produto não encontrado.")
        val snaps = mapOf(p.id to p.snap())
        val change = StockPlanner.planAdjust(p.snap(), newQtyMilli)
        applyChanges(listOf(change), snaps, MovementType.ADJUST, clock(), note = reason?.trim()?.ifEmpty { null })
    }

    // ------------------------------------------------------------------ produtos
    private suspend fun assertUniqueName(name: String, ignoreId: Long) {
        if (dao.activeProducts().any { it.id != ignoreId && it.name.equals(name, ignoreCase = true) }) {
            throw StockException.Invalid("Já existe um produto chamado \"$name\".")
        }
    }

    suspend fun createProduct(
        name: String, unit: String, allowsDecimal: Boolean, photoFile: String?, minStockMilli: Long,
    ): Long = db.withTransaction {
        val n = name.trim()
        if (n.isEmpty()) throw StockException.Invalid("Informe o nome do produto.")
        if (unit.isBlank()) throw StockException.Invalid("Informe a unidade de medida.")
        if (minStockMilli < 0) throw StockException.Invalid("Estoque mínimo inválido.")
        assertUniqueName(n, -1)
        dao.insertProduct(
            ProductEntity(
                name = n, unit = unit.trim(), allowsDecimal = allowsDecimal, photoFile = photoFile,
                minStockMilli = minStockMilli, sortOrder = dao.maxSortOrder() + 1, createdAt = clock(),
            )
        )
    }

    /**
     * Edita um produto. Se a unidade mudar entre unidades compatíveis (kg<->g, L<->ml) o estoque
     * é convertido (com movimentação registrada). Entre unidades incompatíveis só é permitido
     * quando o produto ainda não tem nenhuma movimentação.
     */
    suspend fun updateProduct(
        id: Long, name: String, unit: String, allowsDecimal: Boolean, photoFile: String?, minStockMilli: Long,
    ): Unit = db.withTransaction {
        val old = dao.product(id) ?: throw StockException.NotFound("Produto não encontrado.")
        val n = name.trim()
        val u = unit.trim()
        if (n.isEmpty()) throw StockException.Invalid("Informe o nome do produto.")
        if (u.isEmpty()) throw StockException.Invalid("Informe a unidade de medida.")
        if (minStockMilli < 0) throw StockException.Invalid("Estoque mínimo inválido.")
        assertUniqueName(n, id)

        var stock = old.stockMilli
        var min = minStockMilli
        var convertedNote: String? = null
        if (u != old.unit) {
            if (Units.conversion(old.unit, u) != null) {
                stock = Units.convert(old.stockMilli, old.unit, u)
                    ?: throw StockException.Invalid("A conversão perderia precisão no estoque atual.")
                convertedNote = "Unidade alterada de ${old.unit} para $u (estoque era ${Quantity.withUnit(old.stockMilli, old.unit)})"
            } else if (dao.movementCount(id) > 0) {
                throw StockException.Invalid(
                    "Não é possível trocar ${old.unit} por $u: são unidades incompatíveis e o produto já tem histórico."
                )
            }
        }
        if (!allowsDecimal && (stock % Quantity.SCALE != 0L || min % Quantity.SCALE != 0L)) {
            throw StockException.Invalid("Estoque atual ou mínimo tem casas decimais; a unidade escolhida aceita só inteiros.")
        }
        dao.updateProduct(
            old.copy(
                name = n, unit = u, allowsDecimal = allowsDecimal, photoFile = photoFile,
                stockMilli = stock, minStockMilli = min,
            )
        )
        if (convertedNote != null && old.stockMilli != 0L) {
            // Quantidade física igual; só o número mudou. Registrado para não haver alteração silenciosa.
            dao.insertMovements(
                listOf(
                    MovementEntity(
                        productId = id, productName = n, type = MovementType.ADJUST, deltaMilli = 0, unit = u,
                        beforeMilli = stock, afterMilli = stock, createdAt = clock(), note = convertedNote,
                    )
                )
            )
        }
    }

    /** Exclui de vez se nunca teve movimentação; senão arquiva (some das listas, histórico preservado). */
    suspend fun deleteProduct(id: Long): DeleteResult = db.withTransaction {
        val p = dao.product(id) ?: throw StockException.NotFound("Produto não encontrado.")
        if (p.stockMilli != 0L) {
            throw StockException.Invalid("Zere o estoque (Ajustar estoque) antes de excluir o produto.")
        }
        if (dao.movementCount(id) == 0) {
            dao.deleteProduct(id)
            DeleteResult.DELETED
        } else {
            dao.updateProduct(p.copy(archived = true))
            DeleteResult.ARCHIVED
        }
    }

    /** Limite de alerta de estoque baixo (não mexe na quantidade em estoque). */
    suspend fun setMinStock(id: Long, minMilli: Long): Unit = db.withTransaction {
        val p = dao.product(id) ?: throw StockException.NotFound("Produto não encontrado.")
        if (minMilli < 0) throw StockException.Invalid("Estoque mínimo inválido.")
        if (!p.allowsDecimal && minMilli % Quantity.SCALE != 0L) {
            throw StockException.Invalid("Este produto aceita apenas números inteiros.")
        }
        dao.updateProduct(p.copy(minStockMilli = minMilli))
    }

    suspend fun reorder(idsInOrder: List<Long>): Unit = db.withTransaction {
        idsInOrder.forEachIndexed { index, id -> dao.setSortOrder(id, index) }
    }

    suspend fun setSortMode(mode: SortMode) {
        dao.putSetting(SettingEntity(Settings.SORT_MODE, mode.name))
    }


    /**
     * Edita um pedido ainda ativo (inclusive já pesado). O mapa contém productId -> (solicitado, real).
     * O estoque é ajustado somente pela diferença entre a saída aplicada anteriormente e a nova.
     */
    suspend fun editFinalizedOrder(
        orderId: Long,
        customerName: String?,
        newItems: Map<Long, Pair<Long, Long>>,
    ) = db.withTransaction {
        val order = dao.order(orderId) ?: throw StockException.NotFound("Pedido #$orderId não encontrado.")
        if (order.status != OrderStatus.ACTIVE) throw StockException.Invalid("Pedido cancelado não pode ser editado.")
        val currentItems = dao.itemsOf(orderId)
        if (order.requiresWeighing && currentItems.any { it.weighedMilli == null }) {
            throw StockException.Invalid("Conclua a pesagem real antes de editar este pedido no histórico.")
        }
        if (newItems.isEmpty()) throw StockException.Empty("O pedido precisa ter ao menos um produto.")

        val oldItems = currentItems.associateBy { it.productId }
        val allIds = (oldItems.keys + newItems.keys).toSet()
        val snaps = snapshots(allIds, requireActive = false)
        for ((productId, quantities) in newItems) {
            val product = dao.product(productId) ?: throw StockException.NotFound("Produto não encontrado.")
            if (productId !in oldItems && product.archived) {
                throw StockException.Invalid("Não é possível adicionar produto arquivado: ${product.name}.")
            }
            val requested = quantities.first
            if (requested <= 0) throw StockException.Invalid("A quantidade solicitada deve ser maior que zero.")
            if (!product.allowsDecimal && requested % Quantity.SCALE != 0L) {
                throw StockException.Invalid("${product.name} aceita apenas quantidades inteiras.")
            }
        }

        val entries = ArrayList<WeighEntry>()
        for ((productId, oldItem) in oldItems) {
            val newReal = newItems[productId]?.second ?: 0L
            val previous = oldItem.weighedMilli ?: oldItem.qtyMilli
            if (previous != newReal) entries += WeighEntry(productId, previous, newReal)
        }
        for ((productId, quantities) in newItems) {
            if (productId !in oldItems && quantities.second != 0L) {
                entries += WeighEntry(productId, 0L, quantities.second)
            }
        }
        val changes = if (entries.isEmpty()) emptyList() else StockPlanner.planWeigh(snaps, entries)
        val now = clock()

        dao.updateOrderCustomer(orderId, customerName?.trim()?.take(80)?.ifEmpty { null })

        for ((productId, oldItem) in oldItems) {
            val values = newItems[productId]
            if (values == null) {
                dao.deleteOrderItem(oldItem.id)
            } else {
                dao.updateOrderItem(oldItem.copy(qtyMilli = values.first, weighedMilli = values.second, weighedAt = now))
            }
        }
        for ((productId, values) in newItems) {
            if (productId !in oldItems) {
                val product = snaps.getValue(productId)
                dao.insertOrderItem(
                    OrderItemEntity(
                        orderId = orderId, productId = productId, productName = product.name, unit = product.unit,
                        qtyMilli = values.first, weighedMilli = values.second, weighedAt = now,
                    )
                )
            }
        }

        for (entry in entries) {
            val product = snaps.getValue(entry.productId)
            val requested = newItems[entry.productId]?.first ?: 0L
            dao.insertWeighingLog(
                WeighingLogEntity(
                    orderId = orderId, productId = entry.productId, productName = product.name, unit = product.unit,
                    requestedMilli = requested,
                    previousMilli = entry.previousMilli, newMilli = entry.newMilli,
                    stockDeltaMilli = entry.previousMilli - entry.newMilli, createdAt = now,
                )
            )
        }
        if (changes.isNotEmpty()) {
            applyChanges(
                changes, snaps, MovementType.WEIGH, now, orderId = orderId,
                note = "Edição do pedido #$orderId — ajuste pela diferença da saída real",
            )
        }
    }

    // ------------------------------------------------------------ rascunho persistente
    suspend fun loadOrderDraft(): OrderDraftEntity? = dao.orderDraft()

    suspend fun saveOrderDraft(token: String, customerName: String, inputsJson: String) {
        dao.saveOrderDraft(
            OrderDraftEntity(
                token = token,
                customerName = customerName.take(80),
                inputsJson = inputsJson,
                updatedAt = clock(),
            )
        )
    }

    suspend fun clearOrderDraft() {
        dao.deleteOrderDraft()
    }
}
