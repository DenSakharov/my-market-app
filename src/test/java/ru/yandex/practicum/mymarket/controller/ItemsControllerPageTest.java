package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.service.ItemService;
import ru.yandex.practicum.mymarket.testdata.ItemTestDataFactory;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(ItemsController.class)
class ItemsControllerPageTest {

    private static final long ITEM_ID = 1L;
    private static final long MISSING_ITEM_ID = 404L;

    private final ItemTestDataFactory testData = new ItemTestDataFactory();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ItemService itemService;

    @Test
    void getItem_shouldReturnItemTemplateAndModelAttribute() throws Exception {
        Item item = testData.createItem(
                "Test item",
                "Test description",
                testData.imageBytes(),
                ItemTestDataFactory.IMAGE_CONTENT_TYPE,
                1_200L
        );

        when(itemService.findById(ITEM_ID)).thenReturn(item);

        mockMvc.perform(get("/items/{id}", ITEM_ID))
                .andExpect(status().isOk())
                .andExpect(view().name("item"))
                .andExpect(model().attributeExists("item"));

        verify(itemService).findById(ITEM_ID);
    }

    @Test
    void getItem_shouldReturn404WhenItemDoesNotExist() throws Exception {
        when(itemService.findById(MISSING_ITEM_ID))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

        mockMvc.perform(get("/items/{id}", MISSING_ITEM_ID))
                .andExpect(status().isNotFound());

        verify(itemService).findById(MISSING_ITEM_ID);
    }

    @Test
    void getItem_shouldReturn400WhenIdIsNotNumeric() throws Exception {
        mockMvc.perform(get("/items/abc"))
                .andExpect(status().isBadRequest());
    }
}