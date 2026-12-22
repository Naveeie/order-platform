package com.example.inventory.repository;

import com.example.inventory.model.InventoryItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<InventoryItem, String> {

    /**
     * Single conditional UPDATE: the database row lock makes this safe under concurrency.
     * Returns 1 if the stock was decremented, 0 if the SKU is unknown or stock is insufficient.
     */
    @Modifying(clearAutomatically = true)
    @Query("update InventoryItem i set i.quantity = i.quantity - :qty where i.sku = :sku and i.quantity >= :qty")
    int decrementIfAvailable(@Param("sku") String sku, @Param("qty") int qty);

    /** Puts units back into stock when an expired hold is released. */
    @Modifying(clearAutomatically = true)
    @Query("update InventoryItem i set i.quantity = i.quantity + :qty where i.sku = :sku")
    int restore(@Param("sku") String sku, @Param("qty") int qty);
}
