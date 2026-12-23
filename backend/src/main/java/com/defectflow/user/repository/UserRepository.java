package com.defectflow.user.repository;

import com.defectflow.user.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByCode(String code);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByUsernameIgnoreCase(String username);

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByRoleAndStatus(String role, String status);

    long countByRole(String role);

    long countByStatus(String status);

    @Query("""
            select user
            from User user
            where user.status = 'ACTIVE'
              and user.role in :roles
              and (
                lower(user.username) like lower(concat('%', :query, '%'))
                or lower(user.fullName) like lower(concat('%', :query, '%'))
                or lower(user.email) like lower(concat('%', :query, '%'))
              )
            order by user.fullName
            """)
    List<User> searchActiveByRoles(@Param("query") String query, @Param("roles") List<String> roles);

    @Query("""
            select user
            from User user
            where lower(user.username) like lower(concat('%', :query, '%'))
               or lower(user.fullName) like lower(concat('%', :query, '%'))
               or lower(user.email) like lower(concat('%', :query, '%'))
            order by user.fullName
            """)
    List<User> searchAll(@Param("query") String query);

    long countByRoleAndStatus(String role, String status);
}
