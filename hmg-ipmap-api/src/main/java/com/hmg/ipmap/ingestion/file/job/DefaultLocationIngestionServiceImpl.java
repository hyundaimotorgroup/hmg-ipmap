package com.hmg.ipmap.ingestion.file.job;

import com.hmg.ipmap.ingestion.file.job.error.ErrorCollector;
import com.hmg.ipmap.ingestion.file.job.model.BaseLocation;
import com.hmg.ipmap.ingestion.file.job.model.CityTerritory;
import com.hmg.ipmap.ingestion.file.job.model.ContinentTerritory;
import com.hmg.ipmap.ingestion.file.job.model.CountryTerritory;
import com.hmg.ipmap.ingestion.file.job.model.DefaultLocation;
import com.hmg.ipmap.ingestion.file.job.model.LocationName;
import com.hmg.ipmap.ingestion.file.job.model.RegionTerritory;
import com.hmg.ipmap.ingestion.file.repository.BatchFileDetailRepository;
import com.hmg.ipmap.location.LocationEntity;
import com.hmg.ipmap.location.LocationIdentity;
import com.hmg.ipmap.location.LocationNameEntity;
import com.hmg.ipmap.location.LocationNameId;
import com.hmg.ipmap.location.LocationNameRepository;
import com.hmg.ipmap.location.LocationRepository;
import com.hmg.ipmap.location.LocationService;
import com.hmg.ipmap.location.enums.DefaultLocationLevel;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(value = "app.data-provider", havingValue = "default")
public class DefaultLocationIngestionServiceImpl
        implements LocationIngestionService<DefaultLocation> {

    private final LocationRepository locationRepository;
    private final LocationNameRepository locationNameRepository;
    private final BatchFileDetailRepository batchFileDetailRepository;
    private final LocationService locationService;
    private final IngestionCacheService ingestionCacheService;

    @Override
    public void registerLocation(List<DefaultLocation> locations) {
        log.debug("Register {} locations", locations.size());

        LocationProcessingContext<DefaultLocation> context =
                new LocationProcessingContext<>(locations);
        ingestionCacheService.preloadCache(context);

        locations.forEach(location -> registerLocation(location, context));
        batchUpdateToSuccess(locations);
    }

    private void registerLocation(
            DefaultLocation location, LocationProcessingContext<DefaultLocation> context) {
        String level = location.determineAndGetLevel();
        if (level == null) {
            ErrorCollector.add(location.getFileDetailId(), "The data is unknown");
            return;
        }

        switch (DefaultLocationLevel.valueOf(level)) {
            case COUNTRY -> {
                LocationEntity continent = findOrSaveContinent(location.getContinent(), context);
                findOrSaveCountry(location.getCountry(), continent, context);
            }
            case REGION -> {
                LocationEntity continent = findOrSaveContinent(location.getContinent(), context);
                LocationEntity country =
                        findOrSaveCountry(location.getCountry(), continent, context);
                findOrSaveRegion(location.getRegion(), country, context);
            }
            case CITY -> {
                LocationEntity continent = findOrSaveContinent(location.getContinent(), context);
                LocationEntity country =
                        findOrSaveCountry(location.getCountry(), continent, context);
                LocationEntity parent =
                        location.getRegion() != null
                                ? findOrSaveRegion(location.getRegion(), country, context)
                                : country;
                findOrSaveCity(location.getCity(), parent, context);
            }
            default -> ErrorCollector.add(location.getFileDetailId(), "The data is unknown");
        }
    }

    private LocationEntity findOrSaveContinent(
            ContinentTerritory continent, LocationProcessingContext<DefaultLocation> context) {
        return findOrSave(
                DefaultLocationLevel.CONTINENT,
                continent.getContinentCode(),
                continent.getGeonameId(),
                continent.getContinentName(),
                () -> LocationEntityFactory.of(continent),
                context);
    }

    private LocationEntity findOrSaveCountry(
            CountryTerritory country,
            LocationEntity parent,
            LocationProcessingContext<DefaultLocation> context) {
        return findOrSave(
                DefaultLocationLevel.COUNTRY,
                country.getCountryIsoCode(),
                country.getGeonameId(),
                country.getCountryName(),
                () -> LocationEntityFactory.of(country, parent),
                context);
    }

    private LocationEntity findOrSaveRegion(
            RegionTerritory region,
            LocationEntity parent,
            LocationProcessingContext<DefaultLocation> context) {
        return findOrSave(
                DefaultLocationLevel.REGION,
                region.getRegionCode(),
                region.getGeonameId(),
                region.getRegionName(),
                () -> LocationEntityFactory.of(region, parent),
                context);
    }

    private void findOrSaveCity(
            CityTerritory city,
            LocationEntity parent,
            LocationProcessingContext<DefaultLocation> context) {
        if (city.getGeonameId() == null) {
            saveNew(LocationEntityFactory.of(city, parent));
            return;
        }
        findOrSave(
                DefaultLocationLevel.CITY,
                city.getGeonameId().toString(),
                city.getGeonameId(),
                city.getCityName(),
                () -> LocationEntityFactory.of(city, parent),
                context);
    }

    /**
     * Resolves a location through the batch cache, then the database (by geoname ID when present,
     * otherwise by code and level), and creates it only if neither knows it. The location name is
     * saved in every case.
     */
    private LocationEntity findOrSave(
            DefaultLocationLevel level,
            String code,
            Long geonameId,
            String name,
            Supplier<LocationEntity> newEntity,
            LocationProcessingContext<DefaultLocation> context) {
        String key = LocationIdentity.of(level, code);
        LocationEntity entity = context.getLocationCache().get(key);
        if (entity == null) {
            entity = findExisting(level, code, geonameId).orElseGet(() -> saveNew(newEntity.get()));
            context.getLocationCache().put(key, entity);
        }
        saveLocationName(entity.getId(), name, context);
        return entity;
    }

    private Optional<LocationEntity> findExisting(
            DefaultLocationLevel level, String code, Long geonameId) {
        return geonameId != null
                ? locationRepository.findLocationByGeonameId(geonameId)
                : locationRepository.findByLocationCodeAndLocationLevel(code, level.name());
    }

    /**
     * Saves a location name immediately, skipping the write if the same name was already persisted
     * for this location during the current batch (tracked via {@code locationNameCache}).
     */
    private void saveLocationName(
            Long locationId, String name, LocationProcessingContext<DefaultLocation> context) {
        LocationNameId key = new LocationNameId(locationId, context.getLocaleCode());
        LocationNameEntity existing = context.getLocationNameCache().get(key);
        if (existing != null && Objects.equals(existing.getName(), name)) {
            return;
        }
        LocationNameEntity saved =
                locationNameRepository.save(
                        new LocationNameEntity(locationId, context.getLocaleCode(), name));
        context.getLocationNameCache().put(key, saved);
    }

    private LocationEntity saveNew(LocationEntity entity) {
        LocationEntity saved = locationRepository.save(entity);
        saved.setPathIds(locationService.buildPathIds(saved.getParent(), saved.getId()));
        return locationRepository.save(saved);
    }

    /** Marks all error-free file detail records as SUCCESS in a single batch call. */
    private void batchUpdateToSuccess(List<DefaultLocation> locations) {
        List<Long> successIds =
                locations.stream()
                        .map(BaseLocation::getFileDetailId)
                        .filter(ErrorCollector::hasNoError)
                        .toList();
        if (!successIds.isEmpty()) {
            batchFileDetailRepository.updateAllToSuccessInBatch(successIds);
        }
    }

    @Override
    public void registerLocationName(Set<LocationName> items) {
        // Not applicable for this provider: location names are embedded in the location CSV itself
    }
}
