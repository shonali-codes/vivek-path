package com.renaissancestreet.studio;

record Work(long id, long artistId, String title, int lengthMinutes, String contextNote, Status status) {

    enum Status {
        DRAFT("Draft"), PENDING("In review"), APPROVED("Approved"), FEEDBACK("Feedback");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public boolean isDraft() {
        return status == Status.DRAFT;
    }

    WorkForm toForm() {
        return new WorkForm(title, lengthMinutes, contextNote);
    }
}
