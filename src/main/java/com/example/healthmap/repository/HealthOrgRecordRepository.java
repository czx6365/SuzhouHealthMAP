package com.example.healthmap.repository;

import com.example.healthmap.entity.GeocodeStatus;
import com.example.healthmap.entity.HealthOrgRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HealthOrgRecordRepository extends JpaRepository<HealthOrgRecord, Long> {

    List<HealthOrgRecord> findAllByOrderByCreatedAtDesc();

    List<HealthOrgRecord> findByGeocodeStatusOrderByCreatedAtDesc(GeocodeStatus geocodeStatus);

    List<HealthOrgRecord> findByGeocodeStatusOrderByCreatedAtDesc(GeocodeStatus geocodeStatus, Pageable pageable);

    Optional<HealthOrgRecord> findTopByGeocodeStatusAndOrgNameAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
            GeocodeStatus geocodeStatus,
            String orgName
    );

    Optional<HealthOrgRecord> findTopByGeocodeStatusAndInputAddressAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
            GeocodeStatus geocodeStatus,
            String inputAddress
    );

    Optional<HealthOrgRecord> findTopByGeocodeStatusAndManualAddressAndLongitudeIsNotNullAndLatitudeIsNotNullOrderByUpdatedAtDesc(
            GeocodeStatus geocodeStatus,
            String manualAddress
    );

    @Query("""
            select r
            from HealthOrgRecord r
            where r.geocodeStatus = :status
              and r.longitude is not null
              and r.latitude is not null
              and (:minCount is null or r.checkupCount >= :minCount)
              and (:maxCount is null or r.checkupCount <= :maxCount)
            order by r.checkupCount desc, r.id desc
            """)
    List<HealthOrgRecord> findMapRecords(@Param("status") GeocodeStatus status,
                                         @Param("minCount") Long minCount,
                                         @Param("maxCount") Long maxCount);
}
