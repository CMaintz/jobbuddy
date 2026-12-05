package com.autoapplicant.adapter.persistence.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.autoapplicant.adapter.persistence.PostgresIntegrationTest;
import com.autoapplicant.adapter.persistence.repository.UserJpaRepository;
import com.autoapplicant.domain.user.User;
import com.autoapplicant.domain.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@Import(UserPersistenceAdapter.class)
class UserPersistenceAdapterTest extends PostgresIntegrationTest {

  @Autowired UserPersistenceAdapter users;
  @Autowired UserJpaRepository jpaRepository;

  @Test
  void finds_an_account_by_email_regardless_of_case() {
    User saved = users.save(newUser("Foo@Example.com"));

    assertThat(users.findByEmail("foo@example.com")).map(User::id).contains(saved.id());
  }

  @Test
  void refuses_a_second_account_whose_email_differs_only_in_case() {
    users.save(newUser("anna@example.com"));
    jpaRepository.flush();

    // Postgres aborts the transaction on the violation, so nothing may follow this.
    assertThatThrownBy(
            () -> {
              users.save(newUser("Anna@Example.com"));
              jpaRepository.flush();
            })
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private static User newUser(String email) {
    return new User(null, email, null, null, null, UserRole.USER, true, false, null, null);
  }
}
