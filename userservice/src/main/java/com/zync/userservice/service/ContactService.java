package com.zync.userservice.service;

import com.zync.userservice.dto.request.ContactActionRequest;
import com.zync.userservice.dto.request.ContactRequest;
import com.zync.userservice.dto.response.ContactResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.userservice.model.entity.Contact;
import com.zync.userservice.model.entity.User;
import com.zync.userservice.model.enums.ContactStatus;
import com.zync.userservice.repository.ContactRepository;
import com.zync.userservice.repository.UserRepository;
import com.zync.userservice.kafka.UserEventPublisher;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class ContactService {
    private final ContactRepository contactRepository;
    private final UserRepository userRepository;
    private final UserEventPublisher userEventPublisher;

    /** #11 — POST /users/me/contacts */
    @Transactional @Traced("sendContactRequest")
    public ContactResponse sendContactRequest(String userId, ContactRequest request) {
        if (contactRepository.existsByUserIdAndContactId(userId, request.getContactId()))
            throw new ApiException(ErrorCode.CONTACT_ALREADY_EXISTS);
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        User contactUser = userRepository.findById(request.getContactId()).orElseThrow(() -> new ApiException(ErrorCode.CONTACT_USER_NOT_FOUND));
        Contact contact = Contact.builder().user(user).contact(contactUser).nickname(request.getNickname()).status(ContactStatus.PENDING).build();
        contactRepository.save(contact);

        // Publish FRIEND_REQUEST_SENT event to user.events (async, fire-and-forget)
        userEventPublisher.publishFriendRequestSent(userId, user.getUsername(),
                contactUser.getId(), contactUser.getUsername());

        return ContactResponse.builder().userId(userId).contactId(request.getContactId()).nickname(contact.getNickname())
                .status(contact.getStatus().name()).createdAt(contact.getCreatedAt()).build();
    }

    /** #12 — PATCH /users/me/contacts/:userId */
    @Transactional @Traced("updateContactStatus")
    public ContactResponse updateContactStatus(String userId, String contactUserId, ContactActionRequest request) {
        Contact contact = contactRepository.findByUserIdAndContactId(contactUserId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.CONTACT_REQUEST_NOT_FOUND));
        ContactStatus newStatus = ContactStatus.valueOf(request.getStatus());
        contact.setStatus(newStatus);
        contactRepository.save(contact);

        // Publish FRIEND_REQUEST_ACCEPTED or REJECTED event to user.events
        if (newStatus == ContactStatus.ACCEPTED) {
            userEventPublisher.publishFriendRequestAccepted(userId, null,
                    contact.getUser().getId(), contact.getUser().getUsername());
        } else if (newStatus == ContactStatus.DECLINED) {
            userEventPublisher.publishFriendRequestRejected(userId, null,
                    contact.getUser().getId(), contact.getUser().getUsername());
        }

        return ContactResponse.builder().userId(contact.getUser().getId()).contactId(contact.getContact().getId())
                .nickname(contact.getNickname()).status(contact.getStatus().name()).createdAt(contact.getCreatedAt()).build();
    }
}
