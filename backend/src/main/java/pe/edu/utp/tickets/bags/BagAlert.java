package pe.edu.utp.tickets.bags;

/** A bag just crossed 80 % or 100 % of the purchased hours; handled after the commit (e-mail). */
public record BagAlert(long bagId, int threshold) {
}
