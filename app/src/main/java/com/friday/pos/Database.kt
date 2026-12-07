package com.friday.pos

import android.content.Context
import androidx.room.*

@Entity(tableName = "products")
data class Product(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sku: String = "",
    val price: Double,
    val stock: Int
)

@Entity(tableName = "invoices")
data class Invoice(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customer: String,
    val phone: String,
    val total: Double,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "invoice_lines")
data class InvoiceLine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val productName: String,
    val quantity: Int,
    val unitPrice: Double,
    val lineTotal: Double
)

@Dao
interface FridayDao {
    @Query("SELECT * FROM products ORDER BY name") suspend fun products(): List<Product>
    @Insert suspend fun addProduct(product: Product): Long
    @Update suspend fun updateProduct(product: Product)
@Delete suspend fun deleteProduct(product: Product)
    @Query("SELECT * FROM invoices ORDER BY createdAt DESC") suspend fun invoices(): List<Invoice>
    @Insert suspend fun addInvoice(invoice: Invoice): Long
    @Insert suspend fun addLines(lines: List<InvoiceLine>)
    @Query("SELECT * FROM invoice_lines WHERE invoiceId = :invoiceId ORDER BY id")
    suspend fun invoiceLines(invoiceId: Long): List<InvoiceLine>
    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun productById(id: Long): Product?
    @Query("UPDATE products SET stock = stock - :qty WHERE id = :id AND stock >= :qty")
    suspend fun deductStock(id: Long, qty: Int): Int

    @Transaction
    suspend fun saveInvoiceWithStock(invoice: Invoice, lines: List<InvoiceLine>, deductions: List<Pair<Long, Int>>): Long {
        // Validate all requested quantities before writing invoice data.
        for ((productId, qty) in deductions) {
            val p = productById(productId) ?: error("المنتج غير موجود")
            if (qty <= 0 || p.stock < qty) error("المخزون غير كافٍ للمنتج: ${p.name}")
        }
        val invoiceId = addInvoice(invoice)
        addLines(lines.map { it.copy(invoiceId = invoiceId) })
        for ((productId, qty) in deductions) {
            val changed = deductStock(productId, qty)
            if (changed != 1) error("تعذر خصم المخزون، ألغيت العملية")
        }
        return invoiceId
    }
}

@Database(entities = [Product::class, Invoice::class, InvoiceLine::class], version = 1)
abstract class FridayDatabase : RoomDatabase() {
    abstract fun dao(): FridayDao
    companion object {
        @Volatile private var INSTANCE: FridayDatabase? = null
        fun get(context: Context): FridayDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext, FridayDatabase::class.java, "friday_pos.db"
                ).build().also { INSTANCE = it }
            }
    }
}
