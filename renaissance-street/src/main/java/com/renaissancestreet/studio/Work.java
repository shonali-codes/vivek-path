package com.renaissancestreet.studio;

record Work(long id, long artistId, String title, int lengthMinutes, String contextNote,
            Status status, String reviewerNote) {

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

    /** In review it must hold still; approved, it is permanent. */
    public boolean isEditable() {
        return status == Status.DRAFT || status == Status.FEEDBACK;
    }

    WorkForm toForm() {
        return new WorkForm(title, lengthMinutes, contextNote);
    }
}
