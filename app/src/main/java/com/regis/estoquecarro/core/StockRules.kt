package com.regis.estoquecarro.core

enum class StockLevel { OK, LOW, OUT }

/** Verde (OK), amarelo (baixo: <= mínimo configurado) ou vermelho (esgotado). */
fun stockLevel(stockMilli: Long, minMilli: Long): StockLevel = when {
    stockMilli <= 0 -> StockLevel.OUT
    minMilli > 0 && stockMilli <= minMilli -> StockLevel.LOW
    else -> StockLevel.OK
}

enum class LoadMode { ADD, ADJUST, REPLACE }

enum class WeighStatus { PENDING, PARTIAL, DONE }

/** Nenhum produto pesado = aguardando; alguns = parcial; todos = concluída. */
fun weighStatus(total: Int, weighed: Int): WeighStatus = when {
    weighed <= 0 -> WeighStatus.PENDING
    weighed < total -> WeighStatus.PARTIAL
    else -> WeighStatus.DONE
}

/** previousMilli = última saída já aplicada ao estoque (a solicitada, na primeira pesagem). */
data class WeighEntry(val productId: Long, val previousMilli: Long, val newMilli: Long)

data class ProductSnapshot(
    val id: Long,
    val name: String,
    val unit: String,
    val allowsDecimal: Boolean,
    val stockMilli: Long,
)

data class PlannedChange(val productId: Long, val before: Long, val after: Long) {
    val delta: Long get() = after - before
}

sealed class StockException(message: String) : Exception(message) {
    class Insufficient(val productName: String, val available: Long, val requested: Long, unit: String) :
        StockException(
            "Estoque insuficiente de \"$productName\": disponível ${Quantity.withUnit(available, unit)}, " +
                "pedido ${Quantity.withUnit(requested, unit)}."
        )
    class Invalid(msg: String) : StockException(msg)
    class Empty(msg: String = "Nenhum produto com quantidade informada.") : StockException(msg)
    class AlreadyCancelled : StockException("Este pedido já foi estornado.")
    class NotFound(msg: String) : StockException(msg)
    class Duplicate : StockException("Esta operação já foi registrada.")
}

/**
 * Regras puras de estoque (sem banco de dados). O repositório aplica o resultado dentro de
 * uma transação. Nunca permite estoque negativo nem quantidade acima do disponível.
 */
object StockPlanner {

    private fun snap(products: Map<Long, ProductSnapshot>, id: Long) =
        products[id] ?: throw StockException.NotFound("Produto não encontrado ou indisponível (id $id).")

    private fun check(p: ProductSnapshot, qty: Long) {
        if (qty < 0) throw StockException.Invalid("Quantidade negativa em \"${p.name}\".")
        if (!p.allowsDecimal && qty % Quantity.SCALE != 0L) {
            throw StockException.Invalid("\"${p.name}\" aceita apenas quantidades inteiras.")
        }
    }

    private fun add(p: ProductSnapshot, qty: Long): PlannedChange {
        val after = try { Math.addExact(p.stockMilli, qty) } catch (e: ArithmeticException) {
            throw StockException.Invalid("Quantidade grande demais em \"${p.name}\".")
        }
        return PlannedChange(p.id, p.stockMilli, after)
    }

    fun planSale(products: Map<Long, ProductSnapshot>, items: Map<Long, Long>): List<PlannedChange> {
        items.forEach { (id, q) -> check(snap(products, id), q) }
        val used = items.filterValues { it > 0 }
        if (used.isEmpty()) throw StockException.Empty()
        return used.map { (id, q) ->
            val p = snap(products, id)
            if (q > p.stockMilli) throw StockException.Insufficient(p.name, p.stockMilli, q, p.unit)
            PlannedChange(id, p.stockMilli, p.stockMilli - q)
        }
    }

    fun planRestock(products: Map<Long, ProductSnapshot>, items: Map<Long, Long>): List<PlannedChange> {
        items.forEach { (id, q) -> check(snap(products, id), q) }
        val used = items.filterValues { it > 0 }
        if (used.isEmpty()) throw StockException.Empty()
        return used.map { (id, q) -> add(snap(products, id), q) }
    }

    /** Estorno: devolve exatamente o que o pedido descontou. */
    fun planRefund(products: Map<Long, ProductSnapshot>, items: Map<Long, Long>): List<PlannedChange> {
        val used = items.filterValues { it > 0 }
        if (used.isEmpty()) throw StockException.Empty("Pedido sem itens.")
        return used.map { (id, q) -> add(snap(products, id), q) }
    }

    /**
     * ADD: soma à carga existente. ADJUST: iguala o estoque dos produtos informados ao valor
     * digitado (os demais ficam como estão). REPLACE: zera tudo e deixa só o informado.
     */
    fun planLoad(products: Map<Long, ProductSnapshot>, items: Map<Long, Long>, mode: LoadMode): List<PlannedChange> {
        items.forEach { (id, q) -> check(snap(products, id), q) }
        val result: List<PlannedChange> = when (mode) {
            LoadMode.ADD -> items.filterValues { it > 0 }.map { (id, q) -> add(snap(products, id), q) }
            LoadMode.ADJUST -> items.map { (id, q) -> PlannedChange(id, snap(products, id).stockMilli, q) }
                .filter { it.delta != 0L }
            LoadMode.REPLACE -> {
                if (items.isEmpty()) {
                    throw StockException.Empty("Informe ao menos um produto para substituir o estoque.")
                }
                products.values.map { p -> PlannedChange(p.id, p.stockMilli, items[p.id] ?: 0L) }
                    .filter { it.delta != 0L }
            }
        }
        if (result.isEmpty()) throw StockException.Empty("Nenhuma alteração a registrar.")
        return result
    }

    /**
     * Correção = saída anterior - nova saída real; estoque novo = estoque atual + correção.
     * Só a diferença é aplicada (nunca o pedido inteiro de novo). Devolve só o que muda o estoque.
     */
    fun planWeigh(products: Map<Long, ProductSnapshot>, entries: List<WeighEntry>): List<PlannedChange> {
        if (entries.isEmpty()) throw StockException.Empty("Nenhuma pesagem para salvar.")
        val out = ArrayList<PlannedChange>()
        for (e in entries) {
            val p = snap(products, e.productId)
            check(p, e.newMilli)
            val correction = e.previousMilli - e.newMilli
            if (correction == 0L) continue
            val after = try { Math.addExact(p.stockMilli, correction) } catch (ex: ArithmeticException) {
                throw StockException.Invalid("Quantidade grande demais em \"${p.name}\".")
            }
            if (after < 0) throw StockException.Insufficient(p.name, p.stockMilli, -correction, p.unit)
            out += PlannedChange(p.id, p.stockMilli, after)
        }
        return out
    }

    fun planAdjust(product: ProductSnapshot, newQty: Long): PlannedChange {
        check(product, newQty)
        if (newQty == product.stockMilli) {
            throw StockException.Invalid("A quantidade informada é igual ao estoque atual.")
        }
        return PlannedChange(product.id, product.stockMilli, newQty)
    }
}
