package com.hmg.ipmap.user;

import com.hmg.ipmap.common.enums.UserType;
import com.hmg.ipmap.common.exception.NotFoundException;
import com.hmg.ipmap.common.pagination.PaginationRequest;
import com.hmg.ipmap.common.pagination.PaginationResponse;
import com.hmg.ipmap.common.util.UuidUtil;
import com.hmg.ipmap.user.dto.UserRequestDto;
import com.hmg.ipmap.user.dto.UserResponseDto;
import com.hmg.ipmap.user.exception.ApiKeyUnauthorizeException;
import com.hmg.ipmap.user.exception.UserAlreadyExistException;
import com.hmg.ipmap.user.exception.UserNotFoundException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final UserSearchService searchService;

    @Value("${app.data-provider:default}")
    private String dataProviderProperty;

    public static final String USER_NOT_FOUND = "User not found";

    private static final String USER_WITH_GIVEN_ID_NOT_FOUND = "User with given ID not found";

    @Cacheable(
            value = "users",
            key = "'byApiKey:' + #apiKey",
            cacheManager = "caffeineCacheManager")
    @Override
    public UserEntity findByApiKey(String apiKey) {
        try {
            return userRepository
                    .findByApiKey(apiKey)
                    .orElseThrow(() -> new ApiKeyUnauthorizeException(USER_NOT_FOUND));
        } catch (IncorrectResultSizeDataAccessException _) {
            throw new ApiKeyUnauthorizeException("API key identifies multiple users.");
        }
    }

    @Override
    public PaginationResponse<UserResponseDto> searchWithPagination(PaginationRequest req) {
        return searchService.searchWithPagination(req);
    }

    @Override
    public UserEntity getEntityById(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new NotFoundException(USER_NOT_FOUND));
    }

    @Override
    public UserResponseDto findById(Long targetUserId) {
        return userMapper.toDto(getClientById(targetUserId));
    }

    @Transactional
    @CacheEvict(
            value = {"users", "userList"},
            allEntries = true,
            cacheManager = "caffeineCacheManager")
    @Override
    public UserResponseDto create(UserRequestDto userRequestDto) {
        validateUserNameUniqueness(userRequestDto.name());

        UserEntity user = buildNewUser(userRequestDto);
        UserEntity saved = userRepository.save(user);

        return userMapper.toDto(saved);
    }

    @Transactional
    @CacheEvict(
            value = {"users", "userList"},
            allEntries = true,
            cacheManager = "caffeineCacheManager")
    @Override
    public UserResponseDto update(Long id, UserRequestDto userRequestDto) {
        UserEntity existing = getClientById(id);

        validateUserNameUniquenessForUpdate(userRequestDto.name(), id);

        updateUserFields(existing, userRequestDto);
        UserEntity updated = userRepository.save(existing);

        return userMapper.toDto(updated);
    }

    @Transactional
    @CacheEvict(
            value = {"users", "userList"},
            allEntries = true,
            cacheManager = "caffeineCacheManager")
    @Override
    public void delete(Long id) {
        userRepository.delete(getClientById(id));
    }

    private UserEntity getClientById(Long id) {
        return userRepository
                .findByIdAndUserType(id, UserType.CLIENT)
                .orElseThrow(() -> new UserNotFoundException(USER_WITH_GIVEN_ID_NOT_FOUND));
    }

    private void validateUserNameUniqueness(String name) {
        if (userRepository.findByName(name).isPresent()) {
            throw new UserAlreadyExistException("Username already exists: " + name);
        }
    }

    private void validateUserNameUniquenessForUpdate(String name, Long userId) {
        Optional<UserEntity> existNameOpt = userRepository.findByName(name);
        if (existNameOpt.isPresent() && !existNameOpt.get().getId().equals(userId)) {
            throw new UserAlreadyExistException("Username already exists: " + name);
        }
    }

    private UserEntity buildNewUser(UserRequestDto userRequestDto) {
        UserEntity user = userMapper.toEntity(userRequestDto);

        user.setApiKey(UuidUtil.generateUuid());

        if (user.getResponseTemplate() == null) {
            user.setResponseTemplate(resolveDefaultResponseTemplate());
        }
        user.setUserType(UserType.CLIENT);

        return user;
    }

    private void updateUserFields(UserEntity existing, UserRequestDto userRequestDto) {
        existing.setName(userRequestDto.name());
        existing.setResponseTemplate(
                Optional.ofNullable(userRequestDto.responseTemplate())
                        .orElseGet(this::resolveDefaultResponseTemplate));
    }

    private UserResponseTemplateEnum resolveDefaultResponseTemplate() {
        return UserResponseTemplateEnum.valueOf(dataProviderProperty.toUpperCase());
    }
}
