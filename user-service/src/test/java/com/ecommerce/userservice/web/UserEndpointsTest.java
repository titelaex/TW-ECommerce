package com.ecommerce.userservice.web;

import com.ecommerce.userservice.domain.Role;
import com.ecommerce.userservice.domain.SellerStatus;
import com.ecommerce.userservice.dto.UserResponse;
import com.ecommerce.userservice.service.AddressService;
import com.ecommerce.userservice.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
class UserEndpointsTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    UserService userService;

    @MockitoBean
    AddressService addressService;

    /** La primul login frontend-ul trimite mai multe cereri deodata, iar fiecare incearca sa creeze profilul. */
    @Test
    void firstLoginWithParallelRequestsStillReturnsTheProfile() throws Exception {
        when(userService.getMe("uid-1", null, "CUSTOMER"))
                .thenThrow(new DataIntegrityViolationException("users_pkey"))
                .thenReturn(new UserResponse("uid-1", null, null, null, Role.CUSTOMER, SellerStatus.NONE, null));

        mvc.perform(get("/api/users/me").header("X-User-Id", "uid-1").header("X-User-Role", "CUSTOMER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("uid-1"));
    }

    /** order-service cere judetul la checkout, deci si adresa salvata trebuie sa il aiba. */
    @Test
    void addressWithoutCountyIsRefused() throws Exception {
        mvc.perform(post("/api/users/me/addresses").header("X-User-Id", "uid-1").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"recipientName":"Ana Pop","city":"Cluj-Napoca","street":"Str. Memorandumului 1",
                                 "postalCode":"400114","phone":"0712345678","defaultAddress":true}"""))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(addressService);
    }
}
