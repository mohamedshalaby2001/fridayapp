package com.friday.pos

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AppUser(
    val username: String = "",
    val passwordHash: String = "",
    val role: String = "rep", // "admin" or "rep"
    val repName: String = "",
    val repCode: String = "",
    val repPhone: String = "",
    val isActive: Boolean = true
)

data class CloudProduct(
    val id: String = "",
    val ownerUsername: String = "",
    val name: String = "",
    val sku: String = "",
    val price: Double = 0.0,
    val stock: Int = 0
)

data class StockRequest(
    val id: String = "",
    val repUsername: String = "",
    val repName: String = "",
    val productId: String = "", // empty if new product
    val productName: String = "",
    val sku: String = "",
    val price: Double = 0.0,
    val requestedQty: Int = 0,
    val status: String = "pending", // "pending", "approved", "rejected"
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
                isActive = true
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
        if (!user.isActive) {
            error("تم إيقاف حسابك، يرجى التواصل مع الإدارة")
        }
        return user
    }

    fun listenToUser(username: String, onUpdate: (AppUser?) -> Unit): ListenerRegistration {
        return usersCol.document(username).addSnapshotListener { snap, _ ->
            onUpdate(snap?.toObject(AppUser::class.java))
        }
    }

    fun listenAllUsers(onUpdate: (List<AppUser>) -> Unit): ListenerRegistration {
        return usersCol.addSnapshotListener { snap, _ ->
            val list = snap?.documents?.mapNotNull { it.toObject(AppUser::class.java) }
                ?.sortedBy { it.role != "admin" }
                .orEmpty()
            onUpdate(list)
        }
    }

    fun listenProducts(user: AppUser, onUpdate: (List<CloudProduct>) -> Unit): ListenerRegistration {
        val query = if (user.role == "admin") {
            productsCol
        } else {
            productsCol.whereEqualTo("ownerUsername", user.username)
        }
        return query.addSnapshotListener { snap, _ ->
            val list = snap?.documents?.mapNotNull { doc ->
                doc.toObject(CloudProduct::class.java)?.copy(id = doc.id)
            }?.sortedBy { it.name }.orEmpty()
            onUpdate(list)
        }
    }

    fun listenStockRequests(user: AppUser, onUpdate: (List<StockRequest>) -> Unit): ListenerRegistration {
        val query = if (user.role == "admin") {
            requestsCol.orderBy("createdAt", Query.Direction.DESCENDING)
        } else {
            requestsCol.whereEqualTo("repUsername", user.username)
        }
        return query.addSnapshotListener { snap, _ ->
            val list = snap?.documents?.mapNotNull { doc ->
                doc.toObject(StockRequest::class.java)?.copy(id = doc.id)
            }?.sortedByDescending { it.createdAt }.orEmpty()
            onUpdate(list)
        }
    }

    fun listenInvoices(user: AppUser, onUpdate: (List<CloudInvoice>) -> Unit): ListenerRegistration {
        val query = if (user.role == "admin") {
            invoicesCol.orderBy("createdAt", Query.Direction.DESCENDING)
        } else {
            invoicesCol.whereEqualTo("repUsername", user.username)
        }
        return query.addSnapshotListener { snap, _ ->
            val list = snap?.documents?.mapNotNull { doc ->
                doc.toObject(CloudInvoice::class.java)?.copy(id = doc.id)
            }?.sortedByDescending { it.createdAt }.orEmpty()
            onUpdate(list)
        }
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
            isActive = existing?.isActive ?: true
        )
        usersCol.document(clean).set(user).await()
    }

    suspend fun setUserActive(username: String, active: Boolean) {
        usersCol.document(username).update("isActive", active).await()
    }

    suspend fun submitStockRequest(
        rep: AppUser,
        productId: String,
        name: String,
        sku: String,
        price: Double,
        qty: Int
    ) {
        require(qty > 0) { "الكمية يجب أن تكون أكبر من صفر" }
        val ref = requestsCol.document()
        val req = StockRequest(
            id = ref.id,
            repUsername = rep.username,
            repName = rep.repName.ifBlank { rep.username },
            productId = productId,
            productName = name.trim(),
            sku = sku.trim(),
            price = price,
            requestedQty = qty,
            status = "pending",
            createdAt = System.currentTimeMillis()
        )
        ref.set(req).await()
    }

    suspend fun approveStockRequest(req: StockRequest) {
        db.runTransaction { tx ->
            val reqRef = requestsCol.document(req.id)
            val freshReq = tx.get(reqRef).toObject(StockRequest::class.java)
                ?: error("الطلب غير موجود")
            if (freshReq.status != "pending") error("تمت معالجة هذا الطلب مسبقاً")

            if (freshReq.productId.isNotBlank()) {
                val prodRef = productsCol.document(freshReq.productId)
                val prodSnap = tx.get(prodRef)
                val current = prodSnap.getLong("stock")?.toInt() ?: 0
                tx.update(prodRef, "stock", current + freshReq.requestedQty)
            } else {
                val newProdRef = productsCol.document()
                val newProd = CloudProduct(
                    id = newProdRef.id,
                    ownerUsername = freshReq.repUsername,
                    name = freshReq.productName,
                    sku = freshReq.sku,
                    price = freshReq.price,
                    stock = freshReq.requestedQty
                )
                tx.set(newProdRef, newProd)
            }
            tx.update(reqRef, "status", "approved")
        }.await()
    }

    suspend fun rejectStockRequest(req: StockRequest) {
        requestsCol.document(req.id).update("status", "rejected").await()
    }

    suspend fun adminSaveProduct(product: CloudProduct) {
        if (product.id.isBlank()) {
            val ref = productsCol.document()
            ref.set(product.copy(id = ref.id)).await()
        } else {
            productsCol.document(product.id).set(product).await()
        }
    }

    suspend fun adminDeleteProduct(productId: String) {
        productsCol.document(productId).delete().await()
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
            if (userSnap == null || !userSnap.isActive) {
                error("تم إيقاف حسابك، لا يمكن إتمام العملية")
            }
            val updates = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Int>>()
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