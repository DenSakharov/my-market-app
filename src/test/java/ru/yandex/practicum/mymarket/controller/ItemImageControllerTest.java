package ru.yandex.practicum.mymarket.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import ru.yandex.practicum.mymarket.service.CartService;
import ru.yandex.practicum.mymarket.service.ItemService;
import ru.yandex.practicum.mymarket.testdata.TestDataFactory;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ItemsController.class)
class ItemImageControllerTest {

    private static final long PNG_ITEM_ID = 1L;
    private static final long JPEG_ITEM_ID = 2L;
    private static final long NULL_IMAGE_ITEM_ID = 3L;
    private static final long EMPTY_IMAGE_ITEM_ID = 4L;
    private static final long NULL_CONTENT_TYPE_ITEM_ID = 5L;
    private static final long MISSING_ITEM_ID = 404L;

    private static final String PNG_CONTENT_TYPE = "image/png";
    private static final String JPEG_CONTENT_TYPE = "image/jpeg";

    private final TestDataFactory testData = new TestDataFactory();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ItemService itemService;

    @MockitoBean
    private CartService cartService;

    @Test
    void getItemImage_shouldReturnPngBytesAndContentType() throws Exception {
        byte[] imageBytes = {1, 2, 3, 4};
        when(itemService.findById(PNG_ITEM_ID))
                .thenReturn(testData.createItem(imageBytes, PNG_CONTENT_TYPE));

        mockMvc.perform(get("/items/{id}/image", PNG_ITEM_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(imageBytes));

        verify(itemService).findById(PNG_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturnJpegBytesAndContentType() throws Exception {
        byte[] imageBytes = {5, 6, 7, 8};
        when(itemService.findById(JPEG_ITEM_ID))
                .thenReturn(testData.createItem(imageBytes, JPEG_CONTENT_TYPE));

        mockMvc.perform(get("/items/{id}/image", JPEG_ITEM_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(imageBytes));

        verify(itemService).findById(JPEG_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn404WhenImageIsNull() throws Exception {
        when(itemService.findById(NULL_IMAGE_ITEM_ID))
                .thenReturn(testData.createItem(null, PNG_CONTENT_TYPE));

        mockMvc.perform(get("/items/{id}/image", NULL_IMAGE_ITEM_ID))
                .andExpect(status().isNotFound());

        verify(itemService).findById(NULL_IMAGE_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn404WhenImageIsEmpty() throws Exception {
        when(itemService.findById(EMPTY_IMAGE_ITEM_ID))
                .thenReturn(testData.createItem(new byte[0], PNG_CONTENT_TYPE));

        mockMvc.perform(get("/items/{id}/image", EMPTY_IMAGE_ITEM_ID))
                .andExpect(status().isNotFound());

        verify(itemService).findById(EMPTY_IMAGE_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn404WhenItemDoesNotExist() throws Exception {
        when(itemService.findById(MISSING_ITEM_ID))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

        mockMvc.perform(get("/items/{id}/image", MISSING_ITEM_ID))
                .andExpect(status().isNotFound());

        verify(itemService).findById(MISSING_ITEM_ID);
    }

    @Test
    void getItemImage_shouldUseOctetStreamWhenContentTypeIsNull() throws Exception {
        byte[] imageBytes = {9, 10, 11};
        when(itemService.findById(NULL_CONTENT_TYPE_ITEM_ID))
                .thenReturn(testData.createItem(imageBytes, null));

        mockMvc.perform(get("/items/{id}/image", NULL_CONTENT_TYPE_ITEM_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.APPLICATION_OCTET_STREAM
                ))
                .andExpect(content().bytes(imageBytes));

        verify(itemService).findById(NULL_CONTENT_TYPE_ITEM_ID);
    }

    @Test
    void getItemImage_shouldReturn400WhenIdIsNotNumeric() throws Exception {
        mockMvc.perform(get("/items/abc/image"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(itemService);
    }
}