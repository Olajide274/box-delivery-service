package com.example.boxes.repository;

import com.example.boxes.model.Box;
import com.example.boxes.model.BoxState;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface BoxRepository extends JpaRepository<Box, Long> {

    Optional<Box> findByTxref(String txref);

    boolean existsByTxref(String txref);

    /**
     * Finds a box and locks it until the transaction ends. A second request for the
     * same box waits here, then reads the fresh weight (Question 35).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Box b where b.txref = :txref")
    Optional<Box> findByTxrefForLoading(@Param("txref") String txref);

    /**
     * Boxes that can be loaded: right state, enough battery, and weight still below the limit.
     * The weight is added up from the items, because it is never stored.
     * The order is fixed (by txref) so paging is stable.
     */
    @Query(value = """
            select b from Box b
            where b.state in :states
              and b.batteryCapacity >= :minBattery
              and b.weightLimit > (select coalesce(sum(i.weight), 0) from Item i where i.box = b)
            order by b.txref asc
            """,
            countQuery = """
            select count(b) from Box b
            where b.state in :states
              and b.batteryCapacity >= :minBattery
              and b.weightLimit > (select coalesce(sum(i.weight), 0) from Item i where i.box = b)
            """)
    Page<Box> findAvailableForLoading(@Param("states") Collection<BoxState> states,
                                      @Param("minBattery") int minBattery,
                                      Pageable pageable);
}
