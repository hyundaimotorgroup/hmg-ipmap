package com.hmg.ipmap.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.hmg.ipmap.common.enums.UserType;
import com.hmg.ipmap.common.pagination.PaginationRequest;
import com.hmg.ipmap.user.dto.UserResponseDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class UserSearchServiceTest {
    @Mock private UserRepository repository;
    @Mock private UserMapper mapper;
    @InjectMocks private UserSearchServiceImpl service;

    @Test
    void listingQueriesOnlyClientsAndPreservesPagination() {
        UserEntity client = new UserEntity();
        UserResponseDto dto = new UserResponseDto();
        dto.setUserType(UserType.CLIENT);
        PageRequest pageable = PageRequest.of(2, 5);
        when(repository.findAllByUserType(UserType.CLIENT, pageable))
                .thenReturn(new PageImpl<>(List.of(client), pageable, 11));
        when(mapper.toDto(client)).thenReturn(dto);

        var response = service.searchWithPagination(new PaginationRequest(5, 2));

        assertThat(response.content()).containsExactly(dto);
        assertThat(response.totalElements()).isEqualTo(11);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.number()).isEqualTo(2);
        assertThat(response.size()).isEqualTo(5);
        assertThat(response.numberOfElements()).isEqualTo(1);
        assertThat(response.last()).isTrue();
        assertThat(response.first()).isFalse();
        assertThat(response.empty()).isFalse();
    }

    @Test
    void omittedPaginationUsesDefaultsAndHandlesEmptyResults() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(repository.findAllByUserType(UserType.CLIENT, pageable))
                .thenReturn(Page.empty(pageable));

        var response = service.searchWithPagination(new PaginationRequest(null, null));

        assertThat(response.content()).isEmpty();
        assertThat(response.totalElements()).isZero();
        assertThat(response.totalPages()).isZero();
        assertThat(response.number()).isZero();
        assertThat(response.size()).isEqualTo(20);
        assertThat(response.empty()).isTrue();
    }
}
