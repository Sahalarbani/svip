// Isi email pilihan account picker ke form login Google.
(function () {
  function fill(email) {
    if (!email) return;
    var input = document.querySelector(
      'input[type="email"], input[name="identifier"]'
    );
    if (!input || input.value) return;
    input.focus();
    input.value = email;
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
  }
  try {
    browser.storage.local.get("svipEmail").then(function (data) {
      fill(data && data.svipEmail);
      var tries = 0;
      var timer = setInterval(function () {
        tries++;
        fill(data && data.svipEmail);
        if (tries > 10) clearInterval(timer);
      }, 500);
    });
  } catch (e) {}
})();
