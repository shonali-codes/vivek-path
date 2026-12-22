// Checks the size before a long upload starts, and says that one is under way.
// The server enforces the same limit; the form also works without this script.
const form = document.getElementById("upload");
const video = document.getElementById("video");

video.addEventListener("change", () => {
    const file = video.files[0];
    const tooLarge = file && file.size > Number(video.dataset.maxBytes) - 100_000; // room for the other fields
    const message = tooLarge ? "That file is too large." : "";
    video.setCustomValidity(message);
    document.getElementById("video-problem").textContent = message;
});

form.addEventListener("submit", () => {
    form.querySelector("button").disabled = true;
    document.getElementById("uploading").hidden = false;
});

// Coming back with the browser's Back button must not leave the button disabled.
window.addEventListener("pageshow", () => {
    form.querySelector("button").disabled = false;
    document.getElementById("uploading").hidden = true;
});
