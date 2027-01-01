import { formatDateInZone, shiftIsoDate } from "./calendar.js";

export function bindDateNavigation({
  getCurrentDate,
  getTimezone,
  onSelectDate,
  prevBtnId = "prevDayBtn",
  todayBtnId = "todayBtn",
  nextBtnId = "nextDayBtn",
  pickerId = "datePickerInput"
}) {
  const prevBtn = document.getElementById(prevBtnId);
  const todayBtn = document.getElementById(todayBtnId);
  const nextBtn = document.getElementById(nextBtnId);
  const picker = document.getElementById(pickerId);

  if (prevBtn) {
    prevBtn.addEventListener("click", () => {
      onSelectDate(shiftIsoDate(getCurrentDate(), -1));
    });
  }
  if (nextBtn) {
    nextBtn.addEventListener("click", () => {
      onSelectDate(shiftIsoDate(getCurrentDate(), 1));
    });
  }
  if (todayBtn) {
    todayBtn.addEventListener("click", () => {
      onSelectDate(formatDateInZone(new Date(), getTimezone() || "Asia/Kolkata"));
    });
  }
  if (picker) {
    picker.addEventListener("change", (e) => {
      if (e.target.value) {
        onSelectDate(e.target.value);
      }
    });
  }
}
