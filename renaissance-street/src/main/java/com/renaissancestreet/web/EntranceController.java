package com.renaissancestreet.web;

import com.renaissancestreet.account.AccountRepository;
import com.renaissancestreet.account.StreetUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Sign-in, the two entrances, and what is just inside each one. */
@Controller
class EntranceController {

    private final AccountRepository accounts;

    EntranceController(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/")
    String welcome(@AuthenticationPrincipal StreetUser user,
                   @RequestParam(required = false) String signin, Model model) {
        if (user != null) {
            return "redirect:/home";
        }
        model.addAttribute("signInFailed", "failed".equals(signin));
        return "welcome";
    }

    @GetMapping("/home")
    String home(@AuthenticationPrincipal StreetUser user, Model model) {
        model.addAttribute("name", user.account().displayName());
        model.addAttribute("artist", accounts.isArtist(user.account().id()));
        return "home";
    }

    @GetMapping("/street")
    String street() {
        return "street";
    }

    @GetMapping("/studio")
    String studio() {
        return "studio";
    }

    @PostMapping("/become-an-artist")
    String becomeAnArtist(@AuthenticationPrincipal StreetUser user) {
        accounts.becomeArtist(user.account().id());
        return "redirect:/home";
    }
}
