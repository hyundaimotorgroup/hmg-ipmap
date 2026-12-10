package com.hmg.ipmap.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hmg.ipmap.common.enums.UserType;
import com.hmg.ipmap.common.exception.NotFoundException;
import com.hmg.ipmap.user.UserEntity;
import com.hmg.ipmap.user.UserMapper;
import com.hmg.ipmap.user.UserRepository;
import com.hmg.ipmap.user.UserResponseTemplateEnum;
import com.hmg.ipmap.user.UserServiceImpl;
import com.hmg.ipmap.user.dto.UserRequestDto;
import com.hmg.ipmap.user.dto.UserResponseDto;
import com.hmg.ipmap.user.exception.ApiKeyUnauthorizeException;
import com.hmg.ipmap.user.exception.UserAlreadyExistException;
import com.hmg.ipmap.user.exception.UserNotFoundException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    @Mock private UserRepository repository;
    @Mock private UserMapper mapper;
    @InjectMocks private UserServiceImpl service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "dataProviderProperty", "default");
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(UserResponseTemplateEnum.class)
    void createAlwaysAssignsClientAndGeneratesApiKey(UserResponseTemplateEnum template) {
        UserRequestDto request = new UserRequestDto("client", template);
        UserEntity entity = new UserEntity();
        entity.setResponseTemplate(template);
        UserResponseDto response = new UserResponseDto();
        when(repository.findByName("client")).thenReturn(Optional.empty());
        when(mapper.toEntity(request)).thenReturn(entity);
        when(repository.save(entity)).thenReturn(entity);
        when(mapper.toDto(entity)).thenReturn(response);

        assertThat(service.create(request)).isSameAs(response);
        assertThat(entity.getUserType()).isEqualTo(UserType.CLIENT);
        assertThat(entity.getApiKey()).isNotBlank();
        assertThat(java.util.UUID.fromString(entity.getApiKey())).isNotNull();
        assertThat(entity.getResponseTemplate())
                .isEqualTo(template == null ? UserResponseTemplateEnum.DEFAULT : template);
    }

    @Test
    void duplicateNamePreventsCreation() {
        when(repository.findByName("existing")).thenReturn(Optional.of(new UserEntity()));
        UserRequestDto request = new UserRequestDto("existing", null);
        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(UserAlreadyExistException.class);
        verify(repository, never()).save(any());
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(UserResponseTemplateEnum.class)
    void updatePreservesTypeAndApiKey(UserResponseTemplateEnum template) {
        UserEntity client = client();
        when(repository.findByIdAndUserType(2L, UserType.CLIENT)).thenReturn(Optional.of(client));
        when(repository.findByName("renamed")).thenReturn(Optional.empty());
        when(repository.save(client)).thenReturn(client);
        service.update(2L, new UserRequestDto("renamed", template));

        assertThat(client.getName()).isEqualTo("renamed");
        assertThat(client.getUserType()).isEqualTo(UserType.CLIENT);
        assertThat(client.getApiKey()).isEqualTo("client-key");
        assertThat(client.getResponseTemplate())
                .isEqualTo(template == null ? UserResponseTemplateEnum.DEFAULT : template);
    }

    @Test
    void updateRejectsAnotherAccountsName() {
        UserEntity other = new UserEntity();
        other.setId(3L);
        when(repository.findByIdAndUserType(2L, UserType.CLIENT)).thenReturn(Optional.of(client()));
        when(repository.findByName("other")).thenReturn(Optional.of(other));
        UserRequestDto request = new UserRequestDto("other", null);
        assertThatThrownBy(() -> service.update(2L, request))
                .isInstanceOf(UserAlreadyExistException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void detailReturnsClient() {
        UserEntity client = client();
        UserResponseDto response = new UserResponseDto();
        when(repository.findByIdAndUserType(2L, UserType.CLIENT)).thenReturn(Optional.of(client));
        when(mapper.toDto(client)).thenReturn(response);
        assertThat(service.findById(2L)).isSameAs(response);
    }

    @Test
    void deleteRemovesClient() {
        UserEntity client = client();
        when(repository.findByIdAndUserType(2L, UserType.CLIENT)).thenReturn(Optional.of(client));
        service.delete(2L);
        verify(repository).delete(client);
    }

    @Test
    void adminOrMissingRecordIsUnavailableToAllCrudLookups() {
        when(repository.findByIdAndUserType(1L, UserType.CLIENT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.findById(1L)).isInstanceOf(UserNotFoundException.class);
        UserRequestDto request = new UserRequestDto("admin", null);
        assertThatThrownBy(() -> service.update(1L, request))
                .isInstanceOf(UserNotFoundException.class);
        assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(UserNotFoundException.class);
        verify(repository, never()).findById(any());
        verify(repository, never()).save(any());
        verify(repository, never()).delete(any(UserEntity.class));
    }

    @Test
    void internalLookupsStillReturnAdmin() {
        UserEntity admin = new UserEntity();
        admin.setUserType(UserType.ADMIN);
        when(repository.findById(1L)).thenReturn(Optional.of(admin));
        when(repository.findByApiKey("admin-key")).thenReturn(Optional.of(admin));
        assertThat(service.getEntityById(1L)).isSameAs(admin);
        assertThat(service.findByApiKey("admin-key")).isSameAs(admin);
    }

    @Test
    void internalMissingEntityThrowsNotFound() {
        when(repository.findById(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getEntityById(1L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void missingApiKeyRejectsAuthentication() {
        when(repository.findByApiKey("missing")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.findByApiKey("missing"))
                .isInstanceOf(ApiKeyUnauthorizeException.class);
    }

    @Test
    void ambiguousApiKeyRejectsAuthentication() {
        when(repository.findByApiKey("shared"))
                .thenThrow(new IncorrectResultSizeDataAccessException(1, 2));
        assertThatThrownBy(() -> service.findByApiKey("shared"))
                .isInstanceOf(ApiKeyUnauthorizeException.class);
    }

    private UserEntity client() {
        UserEntity client = new UserEntity();
        client.setId(2L);
        client.setName("client");
        client.setUserType(UserType.CLIENT);
        client.setApiKey("client-key");
        return client;
    }
}
