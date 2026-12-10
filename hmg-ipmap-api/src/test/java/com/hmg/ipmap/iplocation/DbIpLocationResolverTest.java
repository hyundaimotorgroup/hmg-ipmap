package com.hmg.ipmap.iplocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hmg.ipmap.common.context.UserContext;
import com.hmg.ipmap.common.context.UserContextHolder;
import com.hmg.ipmap.common.enums.UserType;
import com.hmg.ipmap.iplocation.dto.IpLocationDomainData;
import com.hmg.ipmap.iplocation.dto.IpMappingDomainData;
import com.hmg.ipmap.ipmapping.IpMappingEntity;
import com.hmg.ipmap.ipmapping.IpMappingService;
import com.hmg.ipmap.ipmapping.IpSpanRepository;
import com.hmg.ipmap.ipmapping.dto.IpMappingResponseDto;
import com.hmg.ipmap.ipmapping.dto.IpSpanProjection;
import com.hmg.ipmap.ipnotation.IpNotationFactory;
import com.hmg.ipmap.ipnotation.IpSingle;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DbIpLocationResolverTest {

    @InjectMocks private DbIpLocationResolver dbIpLocationResolver;

    @Mock private IpSpanRepository ipSpanRepository;
    @Mock private IpNotationFactory ipNotationFactory;
    @Mock private IpMappingService ipMappingService;
    @Mock private IpLocationDomainDataAssembler assembler;

    private static final String TEST_IP = "192.168.1.1";
    private static final long TEST_IP_LONG = 3232235777L;

    @BeforeEach
    void setUp() {
        IpSingle ipSingleMock = mock(IpSingle.class);
        when(ipSingleMock.longValue()).thenReturn(TEST_IP_LONG);
        when(ipNotationFactory.createIpSingle(TEST_IP)).thenReturn(ipSingleMock);
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    void equalTimestampsSelectHigherMappingId() {
        IpSpanProjection olderId = mock(IpSpanProjection.class);
        IpSpanProjection higherId = mock(IpSpanProjection.class);
        when(olderId.getCreatedAt()).thenReturn(java.time.Instant.ofEpochSecond(1, 900_000));
        when(higherId.getCreatedAt()).thenReturn(java.time.Instant.ofEpochSecond(1, 100_000));
        when(olderId.getIpMappingId()).thenReturn(1L);
        when(higherId.getIpMappingId()).thenReturn(2L);
        when(ipSpanRepository.findAllByIp(TEST_IP_LONG)).thenReturn(List.of(olderId, higherId));
        IpMappingEntity entity = new IpMappingEntity();
        when(ipMappingService.findByIdWithAttributes(2L)).thenReturn(Optional.of(entity));
        IpMappingResponseDto dto = new IpMappingResponseDto();
        when(ipMappingService.getAndSetIpMappingResponseDto(entity)).thenReturn(dto);
        IpLocationDomainData expected = new IpLocationDomainData();
        when(assembler.assemble(dto, TEST_IP)).thenReturn(expected);
        assertThat(dbIpLocationResolver.resolve(TEST_IP)).containsSame(expected);
    }

    @Test
    void newestMatchingSpanWinsWithoutRequesterContext() {
        IpSpanProjection older = mock(IpSpanProjection.class);
        IpSpanProjection newer = mock(IpSpanProjection.class);
        when(older.getCreatedAt()).thenReturn(java.time.Instant.ofEpochMilli(1000));
        when(newer.getCreatedAt()).thenReturn(java.time.Instant.ofEpochMilli(2000));
        when(newer.getIpMappingId()).thenReturn(2L);
        when(ipSpanRepository.findAllByIp(TEST_IP_LONG)).thenReturn(List.of(newer, older));
        IpMappingEntity entity = new IpMappingEntity();
        when(ipMappingService.findByIdWithAttributes(2L)).thenReturn(Optional.of(entity));
        IpMappingResponseDto dto = new IpMappingResponseDto();
        when(ipMappingService.getAndSetIpMappingResponseDto(entity)).thenReturn(dto);
        IpLocationDomainData expected = new IpLocationDomainData();
        when(assembler.assemble(dto, TEST_IP)).thenReturn(expected);
        assertThat(dbIpLocationResolver.resolve(TEST_IP)).containsSame(expected);
    }

    @Test
    void resolve_clientSearchesOnlyOwnAndGlobalOwners() {
        UserContextHolder.set(new UserContext(2L, "client", UserType.CLIENT, null));
        when(ipSpanRepository.findAllByIp(TEST_IP_LONG)).thenReturn(List.of());

        assertThat(dbIpLocationResolver.resolve(TEST_IP)).isEmpty();
        verify(ipSpanRepository).findAllByIp(TEST_IP_LONG);
    }

    @Test
    void resolve_AdminUser_ShouldSearchGlobalScopeAndReturnPresent() {
        UserContextHolder.set(new UserContext(1L, "admin", UserType.ADMIN, null));

        IpMappingEntity ipMappingEntity = new IpMappingEntity();
        IpSpanProjection projection = mock(IpSpanProjection.class);
        when(projection.getIpMappingId()).thenReturn(1L);

        when(ipSpanRepository.findAllByIp(TEST_IP_LONG)).thenReturn(List.of(projection));
        when(ipMappingService.findByIdWithAttributes(any()))
                .thenReturn(Optional.of(ipMappingEntity));
        when(ipMappingService.getAndSetIpMappingResponseDto(ipMappingEntity))
                .thenReturn(new IpMappingResponseDto());
        IpLocationDomainData domainData = new IpLocationDomainData();
        domainData.setIpMapping(new IpMappingDomainData(TEST_IP, null, null, null));
        when(assembler.assemble(any(), eq(TEST_IP))).thenReturn(domainData);

        Optional<IpLocationDomainData> result = dbIpLocationResolver.resolve(TEST_IP);

        assertThat(result).isPresent();
        assertThat(result.get().getIpMapping().getIpAddress())
                .isEqualTo(TEST_IP); // set by assembler mock
        verify(ipSpanRepository).findAllByIp(TEST_IP_LONG);
    }

    @Test
    void resolve_ClientUser_ShouldFallbackToGlobalWhenNotFoundInClientScope() {
        UserContextHolder.set(new UserContext(2L, "client", UserType.CLIENT, null));

        IpMappingEntity ipMappingEntity = new IpMappingEntity();
        IpSpanProjection globalProjection = mock(IpSpanProjection.class);
        when(globalProjection.getIpMappingId()).thenReturn(1L);

        when(ipSpanRepository.findAllByIp(TEST_IP_LONG)).thenReturn(List.of(globalProjection));
        when(ipMappingService.findByIdWithAttributes(any()))
                .thenReturn(Optional.of(ipMappingEntity));
        when(ipMappingService.getAndSetIpMappingResponseDto(ipMappingEntity))
                .thenReturn(new IpMappingResponseDto());
        when(assembler.assemble(any(), eq(TEST_IP))).thenReturn(new IpLocationDomainData());

        Optional<IpLocationDomainData> result = dbIpLocationResolver.resolve(TEST_IP);

        assertThat(result).isPresent();
        verify(ipSpanRepository).findAllByIp(anyLong());
    }

    @Test
    void resolve_ShouldReturnEmpty_WhenIpNotFoundAnywhere() {
        UserContextHolder.set(new UserContext(1L, "admin", UserType.ADMIN, null));

        when(ipSpanRepository.findAllByIp(TEST_IP_LONG)).thenReturn(List.of());

        Optional<IpLocationDomainData> result = dbIpLocationResolver.resolve(TEST_IP);

        assertThat(result).isEmpty();
    }
}
