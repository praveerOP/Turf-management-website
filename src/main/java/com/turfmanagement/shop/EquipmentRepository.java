package com.turfmanagement.shop;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EquipmentRepository extends JpaRepository<Equipment, Long> {

    List<Equipment> findAllByOrderByIdAsc();

    /**
     * Atomic check-and-decrement in one statement: the row lock taken by UPDATE serialises
     * concurrent buyers, and "stock >= qty" is re-evaluated on the latest row version,
     * so stock can never go negative and no explicit lock is needed.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Equipment e set e.stock = e.stock - :qty where e.id = :id and e.stock >= :qty")
    int decrementStock(@Param("id") long id, @Param("qty") int qty);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Equipment e set e.stock = e.stock + :qty where e.id = :id")
    int incrementStock(@Param("id") long id, @Param("qty") int qty);
}
