package com.hmg.ipmap.user;

import com.hmg.ipmap.common.enums.UserType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByApiKey(String apiKey);

    Optional<UserEntity> findByName(String name);

    Optional<UserEntity> findByIdAndUserType(Long id, UserType userType);

    Page<UserEntity> findAllByUserType(UserType userType, Pageable pageable);
}
