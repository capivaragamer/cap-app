package com.regis.estoquecarro.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProductEntity::class, OrderEntity::class, OrderItemEntity::class,
        BatchEntity::class, MovementEntity::class, SettingEntity::class, WeighingLogEntity::class, OrderDraftEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): StockDao

    companion object {
        /** v1 -> v2: adiciona o nome do cliente ao pedido. Todos os registros antigos são mantidos (nome nulo). */
        /** v2 -> v3: pesagem real. Mantém todos os dados; pedidos antigos ficam sem pesagem (requiresWeighing = 0). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN requiresWeighing INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE order_items ADD COLUMN weighedMilli INTEGER")
                db.execSQL("ALTER TABLE order_items ADD COLUMN weighedAt INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `weighing_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`orderId` INTEGER NOT NULL, `productId` INTEGER NOT NULL, `productName` TEXT NOT NULL, " +
                        "`unit` TEXT NOT NULL, `requestedMilli` INTEGER NOT NULL, `previousMilli` INTEGER NOT NULL, " +
                        "`newMilli` INTEGER NOT NULL, `stockDeltaMilli` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`orderId`) REFERENCES `orders`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION , " +
                        "FOREIGN KEY(`productId`) REFERENCES `products`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weighing_logs_orderId` ON `weighing_logs` (`orderId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_weighing_logs_productId` ON `weighing_logs` (`productId`)")
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN customerName TEXT")
            }
        }

        /** v3 -> v4: rascunho persistente do pedido em andamento. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `order_drafts` (`id` INTEGER NOT NULL, `token` TEXT NOT NULL, " +
                        "`customerName` TEXT NOT NULL, `inputsJson` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        // Sem fallbackToDestructiveMigration: o banco nunca é apagado por engano.
        fun build(context: Context, name: String = "estoque.db"): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()

        fun inMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }
}
