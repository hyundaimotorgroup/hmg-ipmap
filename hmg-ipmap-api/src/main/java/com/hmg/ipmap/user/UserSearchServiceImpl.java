package com.hmg.ipmap.user;

import com.hmg.ipmap.common.enums.UserType;
import com.hmg.ipmap.common.pagination.PaginationRequest;
import com.hmg.ipmap.common.pagination.PaginationResponse;
import com.hmg.ipmap.user.dto.UserResponseDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserSearchServiceImpl implements UserSearchService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    @Override
    public PaginationResponse<UserResponseDto> searchWithPagination(PaginationRequest req) {
        Pageable pageable = PageRequest.of(req.pageOrDefault(), req.sizeOrDefault());
        log.trace("pageable={}", pageable);

        Page<UserEntity> userEntities = userRepository.findAllByUserType(UserType.CLIENT, pageable);
        Page<UserResponseDto> pageDto = userEntities.map(userMapper::toDto);

        return new PaginationResponse<>(
                pageDto.getContent(),
                pageDto.isLast(),
                pageDto.getTotalElements(),
                pageDto.getTotalPages(),
                pageDto.isFirst(),
                pageDto.getSize(),
                pageDto.getNumber(),
                pageDto.getNumberOfElements(),
                pageDto.isEmpty());
    }
}
