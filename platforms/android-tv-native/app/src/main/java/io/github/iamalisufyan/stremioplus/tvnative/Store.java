package io.github.iamalisufyan.stremioplus.tvnative;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Api;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;

import java.util.ArrayList;
import java.util.List;

/** What the screens share while the app runs: the account's API, addons and library. */
public final class Store {
    private Store() {}
    public static volatile List<Addon> addons = new ArrayList<>();
    public static volatile List<LibraryItem> library = new ArrayList<>();
    /** Home's row titles, hidden ones included, for Edit home rows. */
    public static volatile List<String> homeTitles = new ArrayList<>();

    public static Api api() { return new Api(Account.authKey()); }

    public static LibraryItem libraryItem(String id) {
        for (LibraryItem i : library) if (i.id.equals(id)) return i;
        return null;
    }
}
