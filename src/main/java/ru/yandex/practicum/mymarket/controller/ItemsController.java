package ru.yandex.practicum.mymarket.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import ru.yandex.practicum.mymarket.dto.ItemDto;
import ru.yandex.practicum.mymarket.dto.PagingDto;
import ru.yandex.practicum.mymarket.model.Item;
import ru.yandex.practicum.mymarket.model.ItemSort;
import ru.yandex.practicum.mymarket.service.ItemService;

@Controller
public class ItemsController {

    private final ItemService itemService;

    public ItemsController(ItemService itemService) {
        this.itemService = itemService;
    }

    @GetMapping({"/", "/items"})
    public String getItems(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "NO") ItemSort sort,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "5") int pageSize,
            Model model
    ) {
        var page = itemService.findItems(search, sort, pageNumber, pageSize);

        model.addAttribute("items", page.getContent());
        model.addAttribute("search", search);
        model.addAttribute("sort", sort.name());
        model.addAttribute("paging", new PagingDto(
                pageSize,
                pageNumber,
                page.hasPrevious(),
                page.hasNext()
        ));

        return "items";
    }

    @GetMapping("/items/{id}/image")
    @ResponseBody
    public ResponseEntity<byte[]> getItemImage(@PathVariable Long id) {
        var item = itemService.findById(id);

        if (item.getImage() == null || item.getImage().length == 0) {
            return ResponseEntity.notFound().build();
        }

        var contentType = item.getImageContentType() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(item.getImageContentType());

        return ResponseEntity.ok()
                .contentType(contentType)
                .body(item.getImage());
    }

    @GetMapping("/items/{id}")
    public String getItemPage(
            @PathVariable("id") Long id,
            Model model
    ) {
        Item item = itemService.findById(id);

        ItemDto itemDto = new ItemDto(
                id,
                item.getTitle(),
                item.getDescription(),
                "items/" + id + "/image",
                item.getPrice(),
                0
        );

        model.addAttribute("item", itemDto);
        return "item";
    }
}