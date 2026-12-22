package com.renaissancestreet.studio;

import com.renaissancestreet.account.StreetUser;
import com.renaissancestreet.video.VideoStorage;
import com.renaissancestreet.video.VideoType;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.InputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * The Artist Studio: one's own gallery and works. SecurityConfig lets only artists in;
 * everything addressed by id is checked here to belong to the person asking.
 */
@Controller
@RequestMapping("/studio")
class StudioController {

    static final int WORKS_PER_PAGE = 24;
    static final int UPLOADS_PER_DAY = 10;

    private static final Logger log = LoggerFactory.getLogger(StudioController.class);

    private final GalleryRepository galleries;
    private final WorkRepository works;
    private final VideoStorage videos;
    private final DataSize maxUpload;

    StudioController(GalleryRepository galleries, WorkRepository works, VideoStorage videos,
                     @Value("${spring.servlet.multipart.max-request-size}") DataSize maxUpload) {
        this.galleries = galleries;
        this.works = works;
        this.videos = videos;
        this.maxUpload = maxUpload;
    }

    @GetMapping
    String studio(@AuthenticationPrincipal StreetUser user,
                  @RequestParam(defaultValue = "1") int page, Model model) {
        Gallery gallery = galleries.ofUser(user.account().id());
        int pages = Math.max(1, Math.ceilDiv(works.count(gallery.id()), WORKS_PER_PAGE));
        if (page < 1 || page > pages) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("gallery", gallery);
        model.addAttribute("works", works.page(gallery.id(), page, WORKS_PER_PAGE));
        model.addAttribute("page", page);
        model.addAttribute("pages", pages);
        return "studio/index";
    }

    @GetMapping("/galleries/{id}")
    String gallery(@AuthenticationPrincipal StreetUser user, @PathVariable long id, Model model) {
        model.addAttribute("form", ownGallery(user, id).toForm());
        return "studio/gallery";
    }

    @PostMapping("/galleries/{id}")
    String saveGallery(@AuthenticationPrincipal StreetUser user, @PathVariable long id,
                       @Valid @ModelAttribute("form") GalleryForm form, BindingResult errors) {
        ownGallery(user, id);
        if (!errors.hasErrors()) {
            try {
                galleries.save(id, form);
                return "redirect:/studio";
            } catch (DuplicateKeyException e) {
                errors.rejectValue("username", "taken", "That username is taken.");
            }
        }
        return "studio/gallery";
    }

    @GetMapping("/works/new")
    String newWork(@AuthenticationPrincipal StreetUser user, Model model) {
        if (!galleries.ofUser(user.account().id()).isSetUp()) {
            return "redirect:/studio";
        }
        model.addAttribute("form", new WorkForm(null, null, null));
        return newWorkPage(model);
    }

    @PostMapping("/works")
    String addWork(@AuthenticationPrincipal StreetUser user, @Valid @ModelAttribute("form") WorkForm form,
                   BindingResult errors, @RequestParam(required = false) MultipartFile video, Model model)
            throws IOException {
        Gallery gallery = galleries.ofUser(user.account().id());
        if (!gallery.isSetUp()) {
            return "redirect:/studio";
        }
        String videoError = videoError(video);
        if (videoError == null && works.addedInLastDay(gallery.id()) >= UPLOADS_PER_DAY) {
            videoError = "You’ve added " + UPLOADS_PER_DAY + " works in the last day. Please come back tomorrow.";
        }
        if (videoError == null && !errors.hasErrors()) {
            try {
                return "redirect:/studio/works/" + store(gallery, form, video);
            } catch (IOException e) {
                log.error("Video upload failed", e);
                videoError = "The video didn’t upload. Nothing was saved; please try again.";
            }
        }
        model.addAttribute("videoError", videoError);
        return newWorkPage(model);
    }

    @GetMapping("/works/{id}")
    String work(@AuthenticationPrincipal StreetUser user, @PathVariable long id, Model model) {
        Work work = ownWork(user, id);
        model.addAttribute("work", work);
        model.addAttribute("form", work.toForm());
        return "studio/work";
    }

    @PostMapping("/works/{id}")
    String saveDraft(@AuthenticationPrincipal StreetUser user, @PathVariable long id,
                     @Valid @ModelAttribute("form") WorkForm form, BindingResult errors, Model model) {
        return updateDraft(user, id, form, errors, model, false);
    }

    /** Saves what is on the form too, so what gets reviewed is what the artist sees. */
    @PostMapping("/works/{id}/submit")
    String submit(@AuthenticationPrincipal StreetUser user, @PathVariable long id,
                  @Valid @ModelAttribute("form") WorkForm form, BindingResult errors, Model model) {
        return updateDraft(user, id, form, errors, model, true);
    }

    private String updateDraft(StreetUser user, long id, WorkForm form, BindingResult errors,
                               Model model, boolean submit) {
        Work work = ownWork(user, id);
        if (work.isDraft() && errors.hasErrors()) {
            model.addAttribute("work", work);
            return "studio/work";
        }
        if (work.isDraft()) {
            works.updateDraft(id, form, submit);
        }
        return "redirect:/studio/works/" + id;
    }

    private long store(Gallery gallery, WorkForm form, MultipartFile video) throws IOException {
        String videoId;
        try (InputStream content = video.getInputStream()) {
            videoId = videos.store(form.title(), content, video.getSize());
        }
        try {
            return works.addDraft(gallery.id(), form, videoId);
        } catch (RuntimeException e) {
            log.error("Video {} was stored but its work was not saved", videoId);
            throw e;
        }
    }

    private static String videoError(MultipartFile video) throws IOException {
        if (video == null || video.isEmpty()) {
            return "Choose the video file.";
        }
        try (InputStream content = video.getInputStream()) {
            return VideoType.isVideo(content) ? null : "That file isn’t an MP4, MOV, WebM or MKV video.";
        }
    }

    private String newWorkPage(Model model) {
        model.addAttribute("accept", VideoType.ACCEPT);
        model.addAttribute("maxBytes", maxUpload.toBytes());
        model.addAttribute("maxLabel", maxUpload.toGigabytes() > 0
                ? maxUpload.toGigabytes() + " GB" : maxUpload.toMegabytes() + " MB");
        return "studio/new-work";
    }

    private Gallery ownGallery(StreetUser user, long id) {
        Gallery mine = galleries.ofUser(user.account().id());
        if (mine.id() != id) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return mine;
    }

    /** Someone else's work and one that doesn't exist get the same answer. */
    private Work ownWork(StreetUser user, long id) {
        long mine = galleries.ofUser(user.account().id()).id();
        return works.find(id).filter(work -> work.artistId() == mine)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
    }
}
