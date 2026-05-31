package com.zync.userservice.repository;

import com.zync.userservice.model.entity.Contact;
import com.zync.userservice.model.enums.ContactStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface ContactRepository extends JpaRepository<Contact, String> {
    List<Contact> findByUserIdAndStatus(String userId, ContactStatus status);
    Optional<Contact> findByUserIdAndContactId(String userId, String contactId);
    boolean existsByUserIdAndContactId(String userId, String contactId);
}
