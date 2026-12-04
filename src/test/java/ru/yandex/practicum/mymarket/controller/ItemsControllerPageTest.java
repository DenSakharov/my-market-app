package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.ItemService;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ItemsController.class)
class ItemsControllerPageTest {

    private static final long ITEM_ID = 1L;
    private static final long MISSING_ITEM_ID = 404L;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ItemService itemService;

    @MockitoBean
    private CartService cartService;

    @Test
    void getItem_shouldReturnItemTemplateAndModelAttribute() throws Exception {
        // Arrange
        var itemDto = new ItemDto(
                ITEM_ID,
                "Test item",
                "Test description",
                "/items/1/image",
                1_200L,
                0
        );

        when(itemService.findItemDtoById(ITEM_ID))
                .thenReturn(itemDto);

        // Act & Assert
        mockMvc.perform(get("/items/{id}", ITEM_ID))
                .andExpect(status().isOk())
                .andExpect(view().name("item"))
                .andExpect(model().attribute("item", itemDto));

        verify(itemService).findItemDtoById(ITEM_ID);
    }

    @Test
    void getItem_shouldReturn404WhenItemDoesNotExist() throws Exception {
        // Arrange
        when(itemService.findItemDtoById(MISSING_ITEM_ID))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

        // Act & Assert
        mockMvc.perform(get("/items/{id}", MISSING_ITEM_ID))
                .andExpect(status().isNotFound());

        verify(itemService).findItemDtoById(MISSING_ITEM_ID);
    }

    @Test
    void getItem_shouldReturn400WhenIdIsNotNumeric() throws Exception {
        // Act & Assert
        mockMvc.perform(get("/items/abc"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(itemService, cartService);
    }
}