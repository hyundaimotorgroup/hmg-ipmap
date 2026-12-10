package com.hmg.ipmap.iplocation;

import com.hmg.ipmap.common.exception.NotFoundException;
import com.hmg.ipmap.iplocation.dto.IpLocationDomainData;
import com.hmg.ipmap.iplocation.exception.IpSpanNotFoundException;
import com.hmg.ipmap.ipmapping.IpMappingEntity;
import com.hmg.ipmap.ipmapping.IpMappingService;
import com.hmg.ipmap.ipmapping.IpSpanRepository;
import com.hmg.ipmap.ipmapping.dto.IpMappingResponseDto;
import com.hmg.ipmap.ipmapping.dto.IpSpanProjection;
import com.hmg.ipmap.ipnotation.IpNotationFactory;
import java.util.Comparator;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@Order(2)
@RequiredArgsConstructor
public class DbIpLocationResolver implements IpLocationResolver {

    private final IpSpanRepository ipSpanRepository;
    private final IpNotationFactory ipNotationFactory;
    private final IpMappingService ipMappingService;
    private final IpLocationDomainDataAssembler assembler;

    @Transactional(readOnly = true)
    @Override
    public Optional<IpLocationDomainData> resolve(String ip) {
        try {
            IpSpanProjection ipSpanProjection = findIpSpanByIp(ip);
            IpMappingEntity ipMapping =
                    ipMappingService
                            .findByIdWithAttributes(ipSpanProjection.getIpMappingId())
                            .orElseThrow(() -> new NotFoundException("Ip Mapping not found"));
            IpMappingResponseDto dto = ipMappingService.getAndSetIpMappingResponseDto(ipMapping);

            return Optional.of(assembler.assemble(dto, ip));
        } catch (IpSpanNotFoundException _) {
            log.warn("Ip address location is not found. ip={}", ip);
            return Optional.empty();
        }
    }

    private IpSpanProjection findIpSpanByIp(String ip) {
        long ipAsLong = ipNotationFactory.createIpSingle(ip).longValue();
        return ipSpanRepository.findAllByIp(ipAsLong).stream()
                .max(
                        Comparator.comparingLong(
                                        (IpSpanProjection span) ->
                                                span.getCreatedAt().toEpochMilli())
                                .thenComparing(IpSpanProjection::getIpMappingId))
                .orElseThrow(() -> new IpSpanNotFoundException("Location not found for IP: " + ip));
    }
}
