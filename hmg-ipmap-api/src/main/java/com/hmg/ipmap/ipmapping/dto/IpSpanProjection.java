package com.hmg.ipmap.ipmapping.dto;

import java.time.Instant;

public interface IpSpanProjection {
    Long getId();

    Long getIpMappingId();

    Instant getCreatedAt();
}
