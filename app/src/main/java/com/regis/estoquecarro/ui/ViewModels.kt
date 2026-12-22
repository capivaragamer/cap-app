package com.regis.estoquecarro.ui

import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regis.estoquecarro.EstoqueApp
import com.regis.estoquecarro.backup.BackupPreview
import com.regis.estoquecarro.core.LoadMode
import com.regis.estoquecarro.core.ParseResult
import com.regis.estoquecarro.core.Quantity
import com.regis.estoquecarro.data.DeleteResult
import com.regis.estoquecarro.data.MovementEntity
import com.regis.estoquecarro.data.OrderWithItems
import com.regis.estoquecarro.data.ProductEntity
import com.regis.estoquecarro.data.WeighingLogEntity
import com.regis.estoquecarro.data.Settings
import com.regis.estoquecarro.data.SortMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale
import java.util.UUID
import org.json.JSONObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class EntryKind { ORDER, RESTOCK, LOAD }

/** Catálogo, estoque, histórico, backup. Compartilhado por todas as telas. */
class MainViewModel : ViewModel() {
    private val c = EstoqueApp.container
    private val dao = c.db.dao()
    private val collator = Collator.getInstance(Locale("pt", "BR"))

    /** Rascunhos de pesagem ("pedido:produto" -> texto digitado). Sobrevivem à troca de tela. */
    val weighDrafts = mutableStateMapOf<String, String>()

    init {
        viewModelScope.launch {
            var first = true
            c.restoreEpoch.collect { if (first) first = false else weighDrafts.clear() }
        }
    }

    val sortMode: StateFlow<SortMode> = dao.observeSetting(Settings.SORT_MODE)
        .map { if (it == SortMode.ALPHA.name) SortMode.ALPHA else SortMode.CUSTOM }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SortMode.CUSTOM)

    /** Produtos ativos, na ordem escolhida (personalizada ou alfabética). Mesma lista em todas as abas. */
    val products: StateFlow<List<ProductEntity>> =
        combine(dao.observeActiveProducts(), sortMode) { list, mode ->
            if (mode == SortMode.ALPHA) list.sortedWith { a, b -> collator.compare(a.name, b.name) } else list
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Todos os produtos (inclusive arquivados), por id: usado para mostrar fotos no histórico. */
    val catalog: StateFlow<Map<Long, ProductEntity>> = dao.observeAllProducts()
        .map { l -> l.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val orders: StateFlow<List<OrderWithItems>> = dao.observeOrders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val movements: StateFlow<List<MovementEntity>> = dao.observeAllMovements()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun productFlow(id: Long): Flow<ProductEntity?> = dao.observeProduct(id)
    fun movementsOf(id: Long): Flow<List<MovementEntity>> = dao.observeMovementsOf(id)
    fun orderFlow(id: Long): Flow<OrderWithItems?> = dao.observeOrder(id)

    private fun <T> launchResult(onResult: (Result<T>) -> Unit, block: suspend () -> T) {
        viewModelScope.launch { onResult(runCatching { block() }) }
    }

    fun setSortMode(mode: SortMode) { viewModelScope.launch { c.repo.setSortMode(mode) } }
    fun reorder(ids: List<Long>) { viewModelScope.launch { runCatching { c.repo.reorder(ids) } } }

    fun saveProduct(
        id: Long, name: String, unit: String, allowsDecimal: Boolean, photoFile: String?, minMilli: Long,
        onResult: (Result<Long>) -> Unit,
    ) = launchResult(onResult) {
        if (id == 0L) c.repo.createProduct(name, unit, allowsDecimal, photoFile, minMilli)
        else { c.repo.updateProduct(id, name, unit, allowsDecimal, photoFile, minMilli); id }
    }

    fun deleteProduct(id: Long, photoFile: String?, onResult: (Result<DeleteResult>) -> Unit) =
        launchResult(onResult) {
            val r = c.repo.deleteProduct(id)
            if (r == DeleteResult.DELETED) c.photos.delete(photoFile)
            r
        }

    fun adjustStock(id: Long, newQtyMilli: Long, reason: String?, onResult: (Result<Unit>) -> Unit) =
        launchResult(onResult) { c.repo.adjust(id, newQtyMilli, reason) }

    fun setMinStock(id: Long, minMilli: Long, onResult: (Result<Unit>) -> Unit) =
        launchResult(onResult) { c.repo.setMinStock(id, minMilli) }

    fun weighingLogsFlow(orderId: Long): Flow<List<WeighingLogEntity>> = dao.observeLogsOf(orderId)

    fun saveWeighings(orderId: Long, real: Map<Long, Long>, onResult: (Result<Int>) -> Unit) =
        launchResult(onResult) {
            val n = c.repo.saveWeighings(orderId, real)
            val prefix = "$orderId:"
            weighDrafts.keys.filter { it.startsWith(prefix) }.forEach { weighDrafts.remove(it) }
            n
        }

    fun editOrder(
        id: Long, customerName: String?, items: Map<Long, Pair<Long, Long>>, onResult: (Result<Unit>) -> Unit,
    ) = launchResult(onResult) { c.repo.editFinalizedOrder(id, customerName, items) }

    fun cancelOrder(id: Long, onResult: (Result<Unit>) -> Unit) =
        launchResult(onResult) { c.repo.cancelOrder(id) }

    // ---- fotos
    suspend fun importPhoto(uri: Uri): String = c.photos.import(uri)
    fun deletePhotoFile(name: String?) { c.photos.delete(name) }

    // ---- backup
    fun exportBackup(dest: Uri, onResult: (Result<Map<String, Int>>) -> Unit) =
        launchResult(onResult) { c.backup.export(dest) }

    fun inspectBackup(src: Uri, onResult: (Result<BackupPreview>) -> Unit) =
        launchResult(onResult) { c.backup.inspect(src) }

    fun restoreBackup(preview: BackupPreview, onResult: (Result<Unit>) -> Unit) =
        launchResult(onResult) {
            c.backup.restore(preview)
            c.restoreEpoch.update { it + 1 }
        }
}

/**
 * Mantém os campos da aba e persiste o pedido em andamento no Room.
 * A tela pode ser destruída pelo Android: o banco, não a memória do ViewModel,
 * é a fonte de verdade para recuperar cliente, produtos e quantidades.
 */
class EntryViewModel(val kind: EntryKind) : ViewModel() {
    private val repo = EstoqueApp.container.repo
    private val draftMutex = Mutex()
    private var restoring = kind != EntryKind.ORDER
    private val _ready = MutableStateFlow(kind != EntryKind.ORDER)
    val ready: StateFlow<Boolean> = _ready

    private val _inputs = MutableStateFlow<Map<Long, String>>(emptyMap())
    val inputs: StateFlow<Map<Long, String>> = _inputs

    private val _submitting = MutableStateFlow(false)
    val submitting: StateFlow<Boolean> = _submitting

    private val _customer = MutableStateFlow("")
    val customerName: StateFlow<String> = _customer

    private var token = UUID.randomUUID().toString()

    init {
        if (kind == EntryKind.ORDER) {
            viewModelScope.launch {
                runCatching { repo.loadOrderDraft() }.getOrNull()?.let { draft ->
                    token = draft.token
                    _customer.value = draft.customerName
                    _inputs.value = runCatching {
                        val json = JSONObject(draft.inputsJson)
                        buildMap {
                            val keys = json.keys()
                            while (keys.hasNext()) {
                                val key = keys.next()
                                put(key.toLong(), json.optString(key, ""))
                            }
                        }
                    }.getOrDefault(emptyMap())
                }
                restoring = false
                _ready.value = true
            }
        }

        viewModelScope.launch {
            var first = true
            EstoqueApp.container.restoreEpoch.collect {
                if (first) first = false
                else if (kind == EntryKind.ORDER) {
                    restoring = true
                    _ready.value = false
                    val draft = runCatching { repo.loadOrderDraft() }.getOrNull()
                    _inputs.value = emptyMap()
                    _customer.value = ""
                    token = UUID.randomUUID().toString()
                    if (draft != null) {
                        token = draft.token
                        _customer.value = draft.customerName
                        _inputs.value = runCatching {
                            val json = JSONObject(draft.inputsJson)
                            buildMap {
                                val keys = json.keys()
                                while (keys.hasNext()) {
                                    val key = keys.next()
                                    put(key.toLong(), json.optString(key, ""))
                                }
                            }
                        }.getOrDefault(emptyMap())
                    }
                    restoring = false
                    _ready.value = true
                } else {
                    _inputs.value = emptyMap()
                    _customer.value = ""
                }
            }
        }
    }

    private fun persistDraft() {
        if (kind != EntryKind.ORDER || restoring || _submitting.value) return
        viewModelScope.launch {
            draftMutex.withLock {
                if (!restoring && !_submitting.value) {
                    val json = JSONObject()
                    _inputs.value.forEach { (id, value) -> json.put(id.toString(), value) }
                    runCatching { repo.saveOrderDraft(token, _customer.value, json.toString()) }
                }
            }
        }
    }

    fun setCustomer(name: String) {
        _customer.value = name.take(80)
        persistDraft()
    }

    fun setInput(id: Long, text: String) {
        _inputs.update { if (text.isEmpty()) it - id else it + (id to text) }
        persistDraft()
    }

    /** Botões + e −: passo de 1 para inteiros e 0,5 para produtos fracionados. */
    fun bump(p: ProductEntity, direction: Int) {
        val cur = when (val r = Quantity.parse(_inputs.value[p.id].orEmpty(), p.allowsDecimal)) {
            is ParseResult.Ok -> r.milli
            else -> 0L
        }
        val step = if (p.allowsDecimal) 500L else Quantity.SCALE
        val next = (cur + direction * step).coerceAtLeast(0L)
        setInput(p.id, if (next > 0) Quantity.format(next) else "")
    }

    fun clear() {
        _inputs.value = emptyMap()
        _customer.value = ""
        if (kind == EntryKind.ORDER) viewModelScope.launch {
            draftMutex.withLock { repo.clearOrderDraft() }
        }
    }

    fun submit(items: Map<Long, Long>, mode: LoadMode, onResult: (Result<Long>) -> Unit) {
        if (_submitting.value) return
        _submitting.value = true
        viewModelScope.launch {
            val r = runCatching {
                when (kind) {
                    EntryKind.ORDER -> draftMutex.withLock { repo.placeOrder(token, items, _customer.value) }
                    EntryKind.RESTOCK -> repo.restock(token, items)
                    EntryKind.LOAD -> repo.load(token, items, mode)
                }
            }
            if (r.isSuccess) {
                if (kind == EntryKind.ORDER) runCatching { repo.clearOrderDraft() }
                _inputs.value = emptyMap()
                _customer.value = ""
                token = UUID.randomUUID().toString()
            }
            _submitting.value = false
            onResult(r)
        }
    }

    companion object {
        fun factory(kind: EntryKind) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EntryViewModel(kind) as T
        }
    }
}
