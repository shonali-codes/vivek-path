package com.renaissancestreet.review;

import com.renaissancestreet.account.StreetUser;
import com.renaissancestreet.review.ReviewDesk.Outcome;
import com.renaissancestreet.video.VideoStorage;
import com.renaissancestreet.web.Pages;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** The review queue and audit log. SecurityConfig lets only admins in. */
@Controller
@RequestMapping("/admin")
class ReviewController {

    static final int MAX_NOTE = 2000;

    private final ReviewDesk desk;
    private final AuditLog audit;
    private final VideoStorage videos;

    ReviewController(ReviewDesk desk, AuditLog audit, VideoStorage videos) {
        this.desk = desk;
        this.audit = audit;
        this.videos = videos;
    }

    @GetMapping("/reviews")
    String queue(@RequestParam(defaultValue = "1") int page,
                 @RequestParam(required = false) String notice, Model model) {
        Pages pages = Pages.of(page, desk.waiting());
        model.addAttribute("submissions", desk.queue(pages.size(), pages.offset()));
        model.addAttribute("pages", pages);
        model.addAttribute("alreadyHandled", "handled".equals(notice));
        return "admin/queue";
    }

    @GetMapping("/reviews/{workId}")
    String review(@PathVariable long workId, Model model) {
        return reviewPage(workId, null, null, model);
    }

    @PostMapping("/reviews/{workId}/approve")
    String approve(@AuthenticationPrincipal StreetUser admin, @PathVariable long workId, @RequestParam int round,
                   @RequestParam(required = false) String confirmedHandle, Model model) {
        Outcome outcome = desk.approve(admin.account().id(), workId, round, confirmedHandle);
        if (outcome == Outcome.HANDLE_NOT_CHECKED) {
            return reviewPage(workId, "Check the YouTube handle, then tick the box to approve.", null, model);
        }
        return afterDecision(outcome);
    }

    @PostMapping("/reviews/{workId}/feedback")
    String feedback(@AuthenticationPrincipal StreetUser admin, @PathVariable long workId, @RequestParam int round,
                    @RequestParam(defaultValue = "") String note, Model model) {
        String tidied = note.strip().replace("\r\n", "\n");
        if (tidied.isEmpty() || tidied.length() > MAX_NOTE) {
            model.addAttribute("note", tidied);
            return reviewPage(workId, null, tidied.isEmpty()
                    ? "Tell the artist what to change." : "Keep the note to 2,000 characters.", model);
        }
        return afterDecision(desk.sendFeedback(admin.account().id(), workId, round, tidied));
    }

    @GetMapping("/audit")
    String auditLog(@RequestParam(defaultValue = "1") int page, Model model) {
        Pages pages = Pages.of(page, audit.count());
        model.addAttribute("entries", audit.list(pages.size(), pages.offset()));
        model.addAttribute("pages", pages);
        return "admin/audit";
    }

    private String reviewPage(long workId, String approveError, String noteError, Model model) {
        var submission = desk.find(workId);
        if (submission.isEmpty()) {
            return afterDecision(Outcome.NO_LONGER_WAITING);
        }
        model.addAttribute("work", submission.get());
        model.addAttribute("past", desk.pastReviews(workId));
        model.addAttribute("player", videos.privatePlayer(submission.get().cdnVideoId()).orElse(null));
        model.addAttribute("approveError", approveError);
        model.addAttribute("noteError", noteError);
        return "admin/review";
    }

    private static String afterDecision(Outcome outcome) {
        return "redirect:/admin/reviews" + (outcome == Outcome.DONE ? "" : "?notice=handled");
    }
}
