package com.friday.pos

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AppUser(
    val username: String = "",
    val passwordHash: String = "",
    val role: String = "rep",
    val repName: String = "",
    val repCode: String = "",
    val repPhone: String = "",
    val active: Boolean = true
)

data class CatalogProduct(
    val id: String = "",
    val name: String = "",
    val sku: String = "",
    val price: Double = 0.0
)

data class CloudProduct(
    val id: String = "",
    val ownerUsername: String = "",
    val catalogId: String = "",
    val name: String = "",
    val sku: String = "",
    val price: Double = 0.0,
    val stock: Int = 0
)

data class RequestLine(
    val catalogId: String = "",
    val productName: String = "",
    val sku: String = "",
    val price: Double = 0.0,
    val requestedQty: Int = 0
)

data class StockRequest(
    val id: String = "",
    val repUsername: String = "",
    val repName: String = "",
    val items: List<RequestLine> = emptyList(),
    // Fallback fields for older single-item requests
    val productId: String = "",
    val productName: String = "",
    val sku: String = "",
    val price: Double = 0.0,
    val requestedQty: Int = 0,
    val status: String = "pending",
    val createdAt: Long = System.currentTimeMillis()
)

data class CloudInvoiceItem(
    val productId: String = "",
    val productName: String = "",
    val sku: String = "",
    val quantity: Int = 0,
    val unitPrice: Double = 0.0,
    val lineTotal: Double = 0.0
)

data class CloudInvoice(
    val id: String = "",
    val invoiceNumber: Long = 0L,
    val repUsername: String = "",
    val repName: String = "",
    val repCode: String = "",
    val repPhone: String = "",
    val customer: String = "",
    val phone: String = "",
    val total: Double = 0.0,
    val createdAt: Long = System.currentTimeMillis(),
    val items: List<CloudInvoiceItem> = emptyList()
)

class CloudRepo {
    private val db = FirebaseFirestore.getInstance()
    private val usersCol = db.collection("users")
    private val catalogCol = db.collection("catalog")
    private val productsCol = db.collection("products")
    private val requestsCol = db.collection("stock_requests")
    private val invoicesCol = db.collection("invoices")

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }

    fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    suspend fun ensureDefaultAdmin() {
        val snap = usersCol.document("admin").get().await()
        if (!snap.exists()) {
            val admin = AppUser(
                username = "admin",
                passwordHash = sha256("1234"),
                role = "admin",
                repName = "الإدارة",
                repCode = "ADMIN",
                repPhone = "",
                active = true
            )
            usersCol.document("admin").set(admin).await()
        }
    }

    suspend fun login(username: String, password: String): AppUser {
        ensureDefaultAdmin()
        val cleanUser = username.trim()
        val doc = usersCol.document(cleanUser).get().await()
        val user = doc.toObject(AppUser::class.java)
            ?: error("اسم المستخدم غير موجود")
        if (user.passwordHash != sha256(password)) {
            error("كلمة المرور غير صحيحة")
        }
        if (!user.active) {
            error("تم إيقاف حسابك، يرجى التواصل مع الإدارة")
        }
        return user
    }

    fun listenToUser(username: String, onUpdate: (AppUser?) -> Unit): ListenerRegistration =
        usersCol.document(username).addSnapshotListener { snap, _ ->
            if (snap != null) onUpdate(snap.toObject(AppUser::class.java))
        }

    fun listenAllUsers(onUpdate: (List<AppUser>) -> Unit): ListenerRegistration =
        usersCol.addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { it.toObject(AppUser::class.java) }
                .sortedBy { it.role != "admin" }
            onUpdate(list)
        }

    fun listenCatalog(onUpdate: (List<CatalogProduct>) -> Unit): ListenerRegistration =
        catalogCol.addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { doc ->
                doc.toObject(CatalogProduct::class.java)?.copy(id = doc.id)
            }.sortedBy { it.name }
            onUpdate(list)
        }

    fun listenProducts(user: AppUser, onUpdate: (List<CloudProduct>) -> Unit): ListenerRegistration {
        val query = if (user.role == "admin") productsCol else productsCol.whereEqualTo("ownerUsername", user.username)
        return query.addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { doc ->
                doc.toObject(CloudProduct::class.java)?.copy(id = doc.id)
            }.sortedBy { it.name }
            onUpdate(list)
        }
    }

    fun listenStockRequests(user: AppUser, onUpdate: (List<StockRequest>) -> Unit): ListenerRegistration {
        val query = if (user.role == "admin") requestsCol else requestsCol.whereEqualTo("repUsername", user.username)
        return query.addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { doc ->
                doc.toObject(StockRequest::class.java)?.copy(id = doc.id)
            }.sortedByDescending { it.createdAt }
            onUpdate(list)
        }
    }

    fun listenInvoices(user: AppUser, onUpdate: (List<CloudInvoice>) -> Unit): ListenerRegistration {
        val query = if (user.role == "admin") invoicesCol else invoicesCol.whereEqualTo("repUsername", user.username)
        return query.addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = snap.documents.mapNotNull { doc ->
                doc.toObject(CloudInvoice::class.java)?.copy(id = doc.id)
            }.sortedByDescending { it.createdAt }
            onUpdate(list)
        }
    }

    suspend fun fetchRefresh(user: AppUser): RefreshBundle {
        val cat = catalogCol.get(Source.SERVER).await().documents.mapNotNull {
            it.toObject(CatalogProduct::class.java)?.copy(id = it.id)
        }.sortedBy { it.name }

        val prodQ = if (user.role == "admin") productsCol else productsCol.whereEqualTo("ownerUsername", user.username)
        val prods = prodQ.get(Source.SERVER).await().documents.mapNotNull {
            it.toObject(CloudProduct::class.java)?.copy(id = it.id)
        }.sortedBy { it.name }

        val reqQ = if (user.role == "admin") requestsCol else requestsCol.whereEqualTo("repUsername", user.username)
        val reqs = reqQ.get(Source.SERVER).await().documents.mapNotNull {
            it.toObject(StockRequest::class.java)?.copy(id = it.id)
        }.sortedByDescending { it.createdAt }

        val invQ = if (user.role == "admin") invoicesCol else invoicesCol.whereEqualTo("repUsername", user.username)
        val invs = invQ.get(Source.SERVER).await().documents.mapNotNull {
            it.toObject(CloudInvoice::class.java)?.copy(id = it.id)
        }.sortedByDescending { it.createdAt }

        val users = if (user.role == "admin") {
            usersCol.get(Source.SERVER).await().documents.mapNotNull { it.toObject(AppUser::class.java) }
                .sortedBy { it.role != "admin" }
        } else emptyList()

        return RefreshBundle(cat, prods, reqs, invs, users)
    }

    suspend fun createOrUpdateUser(
        username: String,
        password: String,
        repName: String,
        repCode: String,
        repPhone: String,
        role: String = "rep"
    ) {
        val clean = username.trim()
        require(clean.isNotBlank()) { "اسم المستخدم مطلوب" }
        val existing = usersCol.document(clean).get().await().toObject(AppUser::class.java)
        val hash = if (password.isNotBlank()) sha256(password) else (existing?.passwordHash ?: error("كلمة المرور مطلوبة"))
        val user = AppUser(
            username = clean,
            passwordHash = hash,
            role = existing?.role ?: role,
            repName = repName.trim(),
            repCode = repCode.trim(),
            repPhone = repPhone.trim(),
            isActive = existing?.active ?: true
        )
        usersCol.document(clean).set(user).await()
    }

    suspend fun setUserActive(username: String, active: Boolean) {
        usersCol.document(username).update("active", active).await()
    }

    suspend fun adminSaveCatalogProduct(product: CatalogProduct) {
        val docRef = if (product.id.isBlank()) catalogCol.document() else catalogCol.document(product.id)
        val finalProd = product.copy(id = docRef.id, name = product.name.trim(), sku = product.sku.trim())
        docRef.set(finalProd).await()

        // Sync updated name, sku, and price to all reps' approved stock docs for this catalog item
        val linked = productsCol.whereEqualTo("catalogId", finalProd.id).get().await()
        for (doc in linked.documents) {
            doc.reference.update(
                mapOf("name" to finalProd.name, "sku" to finalProd.sku, "price" to finalProd.price)
            ).await()
        }
    }

    suspend fun adminDeleteCatalogProduct(catalogId: String) {
        catalogCol.document(catalogId).delete().await()
    }

    suspend fun adminSaveProduct(product: CloudProduct) {
        val docRef = if (product.id.isBlank()) productsCol.document() else productsCol.document(product.id)
        docRef.set(product.copy(id = docRef.id)).await()
    }

    suspend fun adminDeleteProduct(productId: String) {
        productsCol.document(productId).delete().await()
    }

    suspend fun submitBatchStockRequest(rep: AppUser, lines: List<RequestLine>) {
        val valid = lines.filter { it.requestedQty > 0 }
        require(valid.isNotEmpty()) { "اختر صنفاً واحداً على الأقل بكمية أكبر من صفر" }
        val ref = requestsCol.document()
        val req = StockRequest(
            id = ref.id,
            repUsername = rep.username,
            repName = rep.repName.ifBlank { rep.username },
            items = valid,
            status = "pending",
            createdAt = System.currentTimeMillis()
        )
        ref.set(req).await()
    }

    suspend fun approveStockRequest(req: StockRequest) {
        val linesToProcess = if (req.items.isNotEmpty()) {
            req.items
        } else if (req.productName.isNotBlank() && req.requestedQty > 0) {
            listOf(
                RequestLine(
                    catalogId = req.productId,
                    productName = req.productName,
                    sku = req.sku,
                    price = req.price,
                    requestedQty = req.requestedQty
                )
            )
        } else {
            emptyList()
        }
        require(linesToProcess.isNotEmpty()) { "الطلب لا يحتوي على أصناف" }

        db.runTransaction { tx ->
            val reqRef = requestsCol.document(req.id)
            val freshReq = tx.get(reqRef).toObject(StockRequest::class.java) ?: error("الطلب غير موجود")
            if (freshReq.status != "pending") error("تمت معالجة هذا الطلب مسبقاً")

            val pendingOps = mutableListOf<() -> Unit>()
            for (line in linesToProcess) {
                val safeKey = if (line.catalogId.isNotBlank()) "${freshReq.repUsername}_${line.catalogId}" else ""
                val targetRef = if (safeKey.isNotBlank()) productsCol.document(safeKey) else productsCol.document()
                val existingSnap = tx.get(targetRef)
                if (existingSnap.exists()) {
                    val curStock = existingSnap.getLong("stock")?.toInt() ?: 0
                    pendingOps.add {
                        tx.update(
                            targetRef,
                            mapOf(
                                "stock" to (curStock + line.requestedQty),
                                "name" to line.productName,
                                "sku" to line.sku,
                                "price" to line.price
                            )
                        )
                    }
                } else {
                    val newProd = CloudProduct(
                        id = targetRef.id,
                        ownerUsername = freshReq.repUsername,
                        catalogId = line.catalogId,
                        name = line.productName,
                        sku = line.sku,
                        price = line.price,
                        stock = line.requestedQty
                    )
                    pendingOps.add { tx.set(targetRef, newProd) }
                }
            }
            pendingOps.forEach { it() }
            tx.update(reqRef, "status", "approved")
        }.await()
    }

    suspend fun rejectStockRequest(req: StockRequest) {
        requestsCol.document(req.id).update("status", "rejected").await()
    }

    suspend fun createInvoiceWithStock(
        user: AppUser,
        customer: String,
        phone: String,
        cart: List<Pair<CloudProduct, Int>>
    ): CloudInvoice {
        require(cart.isNotEmpty()) { "السلة فارغة" }
        val now = System.currentTimeMillis()
        val invNum = (now / 1000L) % 100000L
        val invRef = invoicesCol.document()

        val items = cart.map { (p, q) ->
            CloudInvoiceItem(
                productId = p.id,
                productName = p.name,
                sku = p.sku,
                quantity = q,
                unitPrice = p.price,
                lineTotal = p.price * q
            )
        }
        val total = items.sumOf { it.lineTotal }

        val invoice = CloudInvoice(
            id = invRef.id,
            invoiceNumber = invNum,
            repUsername = user.username,
            repName = user.repName.ifBlank { user.username },
            repCode = user.repCode,
            repPhone = user.repPhone,
            customer = customer.trim(),
            phone = phone.trim(),
            total = total,
            createdAt = now,
            items = items
        )

        db.runTransaction { tx ->
            val userSnap = tx.get(usersCol.document(user.username)).toObject(AppUser::class.java)
            if (userSnap == null || !userSnap.active) {
                error("تم إيقاف حسابك، لا يمكن إتمام العملية")
            }
            val updates = mutableListOf<Pair<DocumentReference, Int>>()
            for ((prod, qty) in cart) {
                val pRef = productsCol.document(prod.id)
                val pSnap = tx.get(pRef)
                val currentStock = pSnap.getLong("stock")?.toInt() ?: 0
                if (qty <= 0 || currentStock < qty) {
                    error("المخزون غير كافٍ للمنتج: ${prod.name}")
                }
                updates.add(pRef to (currentStock - qty))
            }
            for ((pRef, newStock) in updates) {
                tx.update(pRef, "stock", newStock)
            }
            tx.set(invRef, invoice)
        }.await()

        return invoice
    }
}

data class RefreshBundle(
    val catalog: List<CatalogProduct>,
    val products: List<CloudProduct>,
    val requests: List<StockRequest>,
    val invoices: List<CloudInvoice>,
    val users: List<AppUser>
)
