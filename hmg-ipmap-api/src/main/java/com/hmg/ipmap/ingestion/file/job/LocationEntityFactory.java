package com.hmg.ipmap.ingestion.file.job;

import com.hmg.ipmap.ingestion.file.job.model.AbstractTerritory;
import com.hmg.ipmap.ingestion.file.job.model.CityTerritory;
import com.hmg.ipmap.ingestion.file.job.model.ContinentTerritory;
import com.hmg.ipmap.ingestion.file.job.model.CountryTerritory;
import com.hmg.ipmap.ingestion.file.job.model.RegionTerritory;
import com.hmg.ipmap.location.LocationEntity;
import com.hmg.ipmap.location.LocationServiceImpl;
import com.hmg.ipmap.location.enums.DefaultLocationLevel;
import java.util.Map;

public class LocationEntityFactory {
    protected LocationEntityFactory() {
        /* This utility class should not be instantiated */
    }

    /**
     * Creates an unpersisted {@link LocationEntity} for a continent.
     *
     * @param continent the source continent item
     * @return a new, unpersisted continent entity
     */
    public static LocationEntity of(ContinentTerritory continent) {
        return buildLocation(
                continent.getGeonameId(),
                continent.getContinentCode(),
                DefaultLocationLevel.CONTINENT.name(),
                null,
                continent);
    }

    /**
     * Creates an unpersisted {@link LocationEntity} for a country under the given continent.
     *
     * @param country the source country item
     * @param parent the parent continent entity
     * @return a new, unpersisted country entity
     */
    public static LocationEntity of(CountryTerritory country, LocationEntity parent) {
        return buildLocation(
                country.getGeonameId(),
                country.getCountryIsoCode(),
                DefaultLocationLevel.COUNTRY.name(),
                parent,
                country);
    }

    /**
     * Creates an unpersisted {@link LocationEntity} for a region (subdivision level 1) under the
     * given country.
     *
     * @param region the source region item
     * @param parent the parent country entity
     * @return a new, unpersisted region entity
     */
    public static LocationEntity of(RegionTerritory region, LocationEntity parent) {
        return buildLocation(
                region.getGeonameId(), region.getRegionCode(), "REGION", parent, region);
    }

    /**
     * Creates an unpersisted {@link LocationEntity} for a city under the given parent.
     *
     * @param city the source city item
     * @param parent the deepest available parent (subdivision2, subdivision1, or country)
     * @return a new, unpersisted city entity
     */
    public static LocationEntity of(CityTerritory city, LocationEntity parent) {
        return buildLocation(
                city.getGeonameId(), null, DefaultLocationLevel.CITY.name(), parent, city);
    }

    /**
     * Builds a new, unpersisted {@link LocationEntity} from the given parameters.
     *
     * <p>{@code pathIds} is intentionally NOT set here because the entity has no database-generated
     * {@code id} yet. The caller must persist the entity first (to obtain the id) and then call
     * {@link LocationServiceImpl#buildPathIds} to compute and store the path.
     */
    protected static LocationEntity buildLocation(
            Long geonameId,
            String code,
            String level,
            LocationEntity parent,
            AbstractTerritory source) {
        LocationEntity entity = new LocationEntity();
        entity.setGeonameId(geonameId);
        entity.setLocationCode(code);
        entity.setLocationLevel(level);
        entity.setParent(parent);
        entity.setAttributes(Map.of("is_in_european_union", source.isInEuropeanUnion()));
        return entity;
    }
}
