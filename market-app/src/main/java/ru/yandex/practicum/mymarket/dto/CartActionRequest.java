package ru.yandex.practicum.mymarket.dto;

import jakarta.validation.constraints.NotNull;
import ru.yandex.practicum.mymarket.model.CartAction;
import ru.yandex.practicum.mymarket.model.ItemSort;

public class CartActionRequest {

    @NotNull
    private Long id;

    @NotNull
    private CartAction action;

    private String search = "";
    private ItemSort sort = ItemSort.NO;
    private int pageNumber = 1;
    private int pageSize = 5;

    public String getSearch() {
        return search;
    }

    public void setSearch(String search) {
        this.search = search;
    }

    public ItemSort getSort() {
        return sort;
    }

    public void setSort(ItemSort sort) {
        this.sort = sort;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public void setPageNumber(int pageNumber) {
        this.pageNumber = pageNumber;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    public CartAction getAction() {
        return action;
    }

    public void setAction(CartAction action) {
        this.action = action;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }
}