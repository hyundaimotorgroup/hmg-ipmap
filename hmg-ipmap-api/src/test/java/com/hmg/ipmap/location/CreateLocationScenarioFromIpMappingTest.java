package com.hmg.ipmap.location;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.hmg.ipmap.common.context.UserContext;
import com.hmg.ipmap.common.context.UserContextHolder;
import com.hmg.ipmap.common.enums.UserType;
import com.hmg.ipmap.location.dto.LocationDto;
import com.hmg.ipmap.location.enums.DefaultLocationLevel;
import com.hmg.ipmap.location.enums.LocationLevel;
import com.hmg.ipmap.location.exception.LocationNotFoundException;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Scenario-based test for LocationService.createLocation with isFromLocationRequest false covering
 * shared/global location hierarchy scenarios.
 */
@ExtendWith(MockitoExtension.class)
class CreateLocationScenarioFromIpMappingTest {

    @Mock private LocationRepository locationRepository;
    @Mock private LocationMapper locationMapper;
    @Mock private LocationNameRepository locationNameRepository;

    @InjectMocks private LocationServiceImpl locationService;

    private AtomicLong idGenerator;
    private Map<Long, LocationEntity> fakeDatabase;

    @BeforeEach
    void setUp() {
        idGenerator = new AtomicLong(1000L);
        fakeDatabase = new HashMap<>();

        // Mock location mapper - use lenient as not all tests use this
        lenient()
                .when(locationMapper.dtoToEntity(any(LocationDto.class)))
                .thenAnswer(
                        inv -> {
                            LocationDto dto = inv.getArgument(0);
                            LocationEntity entity = new LocationEntity();

                            entity.setLocationCode(dto.getLocationCode());
                            entity.setGeonameId(dto.getGeonameId());
                            entity.setAttributes(
                                    dto.getAttributes() != null
                                            ? dto.getAttributes()
                                            : new HashMap<>());
                            return entity;
                        });

        // Mock repository save - assigns PK ID - use lenient
        lenient()
                .when(locationRepository.save(any(LocationEntity.class)))
                .thenAnswer(
                        inv -> {
                            LocationEntity entity = inv.getArgument(0);
                            if (entity.getId() == null) {
                                entity.setId(idGenerator.getAndIncrement());
                            }
                            // Save parent to fakeDatabase if it exists
                            if (entity.getParent() != null
                                    && !fakeDatabase.containsKey(entity.getParent().getId())) {
                                fakeDatabase.put(entity.getParent().getId(), entity.getParent());
                            }
                            fakeDatabase.put(entity.getId(), entity);
                            return entity;
                        });

        // Mock repository findById - use lenient
        lenient()
                .when(locationRepository.findById(anyLong()))
                .thenAnswer(
                        inv -> {
                            Long id = inv.getArgument(0);
                            return Optional.ofNullable(fakeDatabase.get(id));
                        });

        lenient()
                .when(locationRepository.findLocationByGeonameId(anyLong()))
                .thenAnswer(
                        inv ->
                                fakeDatabase.values().stream()
                                        .filter(l -> l.getGeonameId().equals(inv.getArgument(0)))
                                        .findFirst());
        lenient()
                .when(locationRepository.findLocationByGeonameIdIn(anyList()))
                .thenAnswer(
                        inv -> {
                            List<Long> ids = inv.getArgument(0);
                            return fakeDatabase.values().stream()
                                    .filter(l -> ids.contains(l.getGeonameId()))
                                    .toList();
                        });

        // Mock location name repository - use lenient
        lenient()
                .when(locationNameRepository.saveAll(anyList()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(locationNameRepository.findAllByLocationId(anyLong())).thenReturn(List.of());

        // Mock user service - use lenient

        // Mock findHierarchyWithNames - walks parent chain in fakeDatabase (self + all ancestors)
        lenient()
                .when(locationRepository.findHierarchyWithNames(anyLong()))
                .thenAnswer(
                        inv -> {
                            Long id = inv.getArgument(0);
                            List<LocationEntity> hierarchy = new ArrayList<>();
                            LocationEntity current = fakeDatabase.get(id);
                            while (current != null) {
                                hierarchy.add(current);
                                Long parentId =
                                        current.getParent() != null
                                                ? current.getParent().getId()
                                                : null;
                                current = parentId != null ? fakeDatabase.get(parentId) : null;
                            }
                            return hierarchy;
                        });
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
        fakeDatabase.clear();
    }

    // ==================== HELPER METHODS ====================

    private LocationDto buildLocationDto(String code, Long geonameId) {
        LocationDto dto = new LocationDto();

        dto.setLocationCode(code);
        dto.setGeonameId(geonameId);
        dto.setNames(new HashMap<>());
        dto.setAttributes(new HashMap<>());
        return dto;
    }

    private LocationDto buildLocationDto(Long geonameId) {
        LocationDto dto = new LocationDto();
        dto.setGeonameId(geonameId);
        return dto;
    }

    // Overload with geonameId and attributes for exact matching
    private LocationEntity createExistingLocationEntity(
            String code,
            String level,
            LocationEntity parent,
            Long geonameId,
            Map<String, Object> attributes) {
        LocationEntity entity = new LocationEntity();
        entity.setId(idGenerator.getAndIncrement());

        entity.setLocationCode(code);
        entity.setLocationLevel(level);
        entity.setParent(parent);
        entity.setGeonameId(geonameId);
        entity.setAttributes(attributes != null ? attributes : new HashMap<>());
        entity.setNames(List.of());

        if (parent != null && !fakeDatabase.containsKey(parent.getId())) {
            fakeDatabase.put(parent.getId(), parent);
        }
        fakeDatabase.put(entity.getId(), entity);
        return entity;
    }

    // Convenience overload with just geonameId (attributes defaults to empty)
    private LocationEntity createExistingLocationEntity(
            String code, String level, LocationEntity parent, Long geonameId) {
        return createExistingLocationEntity(code, level, parent, geonameId, new HashMap<>());
    }

    private void mockExistingLocation(LocationEntity entity) {
        lenient()
                .when(locationRepository.findLocationByGeonameId(entity.getGeonameId()))
                .thenReturn(Optional.of(entity));
    }

    private void mockNoExistingLocation(Long geonameId) {
        lenient()
                .when(locationRepository.findLocationByGeonameId(geonameId))
                .thenReturn(Optional.empty());
    }

    // ==================== SHARED HIERARCHY SCENARIOS (G1-G8) ====================

    @Nested
    @DisplayName("Shared hierarchy scenarios")
    class HierarchyScenarios {

        @BeforeEach
        void setupGlobalContext() {
            UserContextHolder.set(new UserContext(1L, "admin", UserType.ADMIN, null));
        }

        @Test
        @DisplayName("G1: All are new → Create all (City, Country, Continent)")
        void testG1_AllNew_CreateAll() {
            // Given: All locations are new
            LocationDto continent = buildLocationDto("AS", 1L);
            LocationDto country = buildLocationDto("JP", 2L);
            LocationDto city = buildLocationDto("Tokyo", 3L);

            mockNoExistingLocation(1L);
            mockNoExistingLocation(2L);
            mockNoExistingLocation(3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            assertNotNull(response.get(DefaultLocationLevel.CONTINENT));
            assertNotNull(response.get(DefaultLocationLevel.COUNTRY));
            assertNotNull(response.get(DefaultLocationLevel.CITY));

            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify proper hierarchy: Continent → Country → City
            LocationEntity savedContinent =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(1L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedContinent);
            assertNull(savedContinent.getParent());

            LocationEntity savedCountry =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(2L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCountry);
            assertNotNull(savedCountry.getParent());
            assertEquals(savedContinent.getId(), savedCountry.getParent().getId());

            LocationEntity savedCity =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(3L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCity);
            assertNotNull(savedCity.getParent());
            assertEquals(savedCountry.getId(), savedCity.getParent().getId());
        }

        @Test
        @DisplayName("G2: Only City exists → Update City, Create Country & Continent")
        void testG2_OnlyCityExists_UpdateCityCreateRest() {
            // Given: City exists without proper parent hierarchy
            LocationEntity existingCity = createExistingLocationEntity("Tokyo", "CITY", null, 3L);

            mockExistingLocation(existingCity);
            mockNoExistingLocation(2L);
            mockNoExistingLocation(1L);

            LocationDto continent = buildLocationDto("AS", 1L);
            LocationDto country = buildLocationDto("JP", 2L);
            LocationDto city = buildLocationDto("Tokyo", 3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify hierarchy: Continent (no parent) → Country (parent: Continent) → City (parent:
            // Country)
            LocationEntity savedContinent =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(1L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedContinent);
            assertNull(savedContinent.getParent());

            LocationEntity savedCountry =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(2L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCountry);
            assertNotNull(savedCountry.getParent());
            assertEquals(savedContinent.getId(), savedCountry.getParent().getId());

            LocationEntity savedCity = fakeDatabase.get(existingCity.getId());
            assertNotNull(savedCity);
            assertNotNull(savedCity.getParent());
            assertEquals(savedCountry.getId(), savedCity.getParent().getId());
        }

        @Test
        @DisplayName("G3: City & Country exist → Update both, Create Continent")
        void testG3_CityAndCountryExist_UpdateBothCreateContinent() {
            // Given: City & Country exist with proper hierarchy, but need new Continent parent
            LocationEntity existingCountry =
                    createExistingLocationEntity("JP", "COUNTRY", null, 2L);
            LocationEntity existingCity =
                    createExistingLocationEntity("Tokyo", "CITY", existingCountry, 3L);

            mockExistingLocation(existingCity);
            mockExistingLocation(existingCountry);
            mockNoExistingLocation(1L);

            LocationDto continent = buildLocationDto("AS", 1L);
            LocationDto country = buildLocationDto("JP", 2L);
            LocationDto city = buildLocationDto("Tokyo", 3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify hierarchy: Continent → Country → City
            LocationEntity savedContinent =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(1L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedContinent);
            assertNull(savedContinent.getParent());

            LocationEntity savedCountry = fakeDatabase.get(existingCountry.getId());
            assertNotNull(savedCountry);
            assertNotNull(savedCountry.getParent());
            assertEquals(savedContinent.getId(), savedCountry.getParent().getId());

            LocationEntity savedCity = fakeDatabase.get(existingCity.getId());
            assertNotNull(savedCity);
            assertNotNull(savedCity.getParent());
            assertEquals(savedCountry.getId(), savedCity.getParent().getId());
        }

        @Test
        @DisplayName(("G4: Only ID Exist, lookup only"))
        void testG4_IDOnlyExist_LookupAll() {
            // Given: All locations exist with proper hierarchy
            LocationEntity existingContinent =
                    createExistingLocationEntity("AS", "CONTINENT", null, 1L);
            LocationEntity existingCountry =
                    createExistingLocationEntity("JP", "COUNTRY", existingContinent, 2L);
            LocationEntity existingCity =
                    createExistingLocationEntity("Tokyo", "CITY", existingCountry, 3L);

            mockExistingLocation(existingContinent);
            mockExistingLocation(existingCountry);
            mockExistingLocation(existingCity);

            LocationDto continent = buildLocationDto(1L);
            LocationDto country = buildLocationDto(2L);
            LocationDto city = buildLocationDto(3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(0)).save(any(LocationEntity.class));

            assertEquals(
                    response.get(DefaultLocationLevel.CONTINENT).getGeonameId(),
                    continent.getGeonameId());
            assertEquals(
                    response.get(DefaultLocationLevel.COUNTRY).getGeonameId(),
                    country.getGeonameId());
            assertEquals(
                    response.get(DefaultLocationLevel.CITY).getGeonameId(), city.getGeonameId());
        }

        @Test
        @DisplayName(("G5: Only ID Exist, lookup not exist -> throw exception"))
        void testG5_IDOnlyExist_LookupNotExist_shouldThrowException() {
            // Given: All locations exist with proper hierarchy

            LocationDto continent = buildLocationDto(1L);
            LocationDto country = buildLocationDto(2L);
            LocationDto city = buildLocationDto(3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            assertThrows(
                    LocationNotFoundException.class,
                    () -> locationService.createLocation(locationMap, false));
        }

        @Test
        @DisplayName("G6: All exist → Update all")
        void testG6_AllExist_UpdateAll() {
            // Given: All locations exist with proper hierarchy
            LocationEntity existingContinent =
                    createExistingLocationEntity("AS", "CONTINENT", null, 1L);
            LocationEntity existingCountry =
                    createExistingLocationEntity("JP", "COUNTRY", existingContinent, 2L);
            LocationEntity existingCity =
                    createExistingLocationEntity("Tokyo", "CITY", existingCountry, 3L);

            mockExistingLocation(existingContinent);
            mockExistingLocation(existingCountry);
            mockExistingLocation(existingCity);

            LocationDto continent = buildLocationDto("AS-UPDATED", 1L);
            LocationDto country = buildLocationDto("JP-UPDATED", 2L);
            LocationDto city = buildLocationDto("Tokyo-UPDATED", 3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify updates occurred and hierarchy maintained
            LocationEntity savedContinent = fakeDatabase.get(existingContinent.getId());
            assertEquals("AS-UPDATED", savedContinent.getLocationCode());
            assertNull(savedContinent.getParent());

            LocationEntity savedCountry = fakeDatabase.get(existingCountry.getId());
            assertEquals("JP-UPDATED", savedCountry.getLocationCode());
            assertEquals(savedContinent.getId(), savedCountry.getParent().getId());

            LocationEntity savedCity = fakeDatabase.get(existingCity.getId());
            assertEquals("Tokyo-UPDATED", savedCity.getLocationCode());
            assertEquals(savedCountry.getId(), savedCity.getParent().getId());
        }

        @Test
        @DisplayName("G7: Only Country & Continent exist → Create City, Rest updated")
        void testG7_CountryAndContinentExist_CreateCityUpdateRest() {
            // Given: Country & Continent exist with proper hierarchy
            LocationEntity existingContinent =
                    createExistingLocationEntity("AS", "CONTINENT", null, 1L);
            LocationEntity existingCountry =
                    createExistingLocationEntity("JP", "COUNTRY", existingContinent, 2L);

            mockExistingLocation(existingContinent);
            mockExistingLocation(existingCountry);
            mockNoExistingLocation(3L);

            LocationDto continent = buildLocationDto("AS", 1L);
            LocationDto country = buildLocationDto("JP", 2L);
            LocationDto city = buildLocationDto("Tokyo", 3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify City was created with Country as parent
            LocationEntity savedCity =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(3L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCity);
            assertEquals("CITY", savedCity.getLocationLevel());
            assertNotNull(savedCity.getParent());
            assertEquals(existingContinent.getId(), existingCountry.getParent().getId());
            assertEquals(existingCountry.getId(), savedCity.getParent().getId());
        }

        @Test
        @DisplayName("G8: Only Continent exists → Create City & Country, Continent not update")
        void testG8_OnlyContinentExists_CreateCityAndCountryNoUpdateContinent() {
            // Given: Continent exists
            LocationEntity existingContinent =
                    createExistingLocationEntity("AS", "CONTINENT", null, 1L);

            mockExistingLocation(existingContinent);
            mockNoExistingLocation(2L);
            mockNoExistingLocation(3L);

            LocationDto continent = buildLocationDto("AS", 1L);
            LocationDto country = buildLocationDto("JP", 2L);
            LocationDto city = buildLocationDto("Tokyo", 3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify hierarchy: Continent → Country (new) → City (new)
            LocationEntity savedContinent = fakeDatabase.get(existingContinent.getId());
            assertNull(savedContinent.getParent());

            LocationEntity savedCountry =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(2L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCountry);
            assertEquals(savedContinent.getId(), savedCountry.getParent().getId());

            LocationEntity savedCity =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(3L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCity);
            assertEquals(savedCountry.getId(), savedCity.getParent().getId());
        }

        @Test
        @DisplayName("G9: City & Continent exist → Update both, Create Country")
        void testG9_CityAndContinentExist_UpdateBothCreateCountry() {
            // Given: City & Continent exist, but City needs Country parent
            LocationEntity existingContinent =
                    createExistingLocationEntity("AS", "CONTINENT", null, 1L);
            LocationEntity existingCity = createExistingLocationEntity("Tokyo", "CITY", null, 3L);

            mockExistingLocation(existingContinent);
            mockNoExistingLocation(2L);
            mockExistingLocation(existingCity);

            LocationDto continent = buildLocationDto("AS", 1L);
            LocationDto country = buildLocationDto("JP", 2L);
            LocationDto city = buildLocationDto("Tokyo", 3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify hierarchy: Continent → Country (new) → City (realigned)
            LocationEntity savedCountry =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(2L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCountry);
            assertEquals(existingContinent.getId(), savedCountry.getParent().getId());

            LocationEntity savedCity = fakeDatabase.get(existingCity.getId());
            assertNotNull(savedCity);
            assertNotNull(savedCity.getParent());
            assertEquals(savedCountry.getId(), savedCity.getParent().getId());
        }

        @Test
        @DisplayName("G10: Only Country exists → Create City & Continent, Update Country")
        void testG9_OnlyCountryExists_CreateCityAndContinentUpdateCountry() {
            // Given: Country exists without parent
            LocationEntity existingCountry =
                    createExistingLocationEntity("JP", "COUNTRY", null, 2L);

            mockNoExistingLocation(1L);
            mockExistingLocation(existingCountry);
            mockNoExistingLocation(3L);

            LocationDto continent = buildLocationDto("AS", 1L);
            LocationDto country = buildLocationDto("JP", 2L);
            LocationDto city = buildLocationDto("Tokyo", 3L);

            Map<LocationLevel, LocationDto> locationMap =
                    buildLocationMap(continent, country, city);

            // When
            Map<LocationLevel, LocationDto> response =
                    locationService.createLocation(locationMap, false);

            // Then
            assertNotNull(response);
            verify(locationRepository, times(3)).save(any(LocationEntity.class));

            // Verify hierarchy: Continent (new) → Country (realigned) → City (new)
            LocationEntity savedContinent =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(1L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedContinent);
            assertNull(savedContinent.getParent());

            LocationEntity savedCountry = fakeDatabase.get(existingCountry.getId());
            assertNotNull(savedCountry.getParent());
            assertEquals(savedContinent.getId(), savedCountry.getParent().getId());

            LocationEntity savedCity =
                    fakeDatabase.values().stream()
                            .filter(e -> e.getGeonameId().equals(3L))
                            .findFirst()
                            .orElse(null);
            assertNotNull(savedCity);
            assertEquals(savedCountry.getId(), savedCity.getParent().getId());
        }
    }

    // ==================== CLIENT SCOPE SCENARIOS (C1-C8) ====================

    private Map<LocationLevel, LocationDto> buildLocationMap(
            LocationDto continent, LocationDto country, LocationDto city) {
        Map<LocationLevel, LocationDto> map = new java.util.LinkedHashMap<>();
        map.put(DefaultLocationLevel.CONTINENT, continent);
        map.put(DefaultLocationLevel.COUNTRY, country);
        map.put(DefaultLocationLevel.REGION, null);
        map.put(DefaultLocationLevel.CITY, city);
        return map;
    }
}
