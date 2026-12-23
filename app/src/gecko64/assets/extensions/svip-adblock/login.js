// Isi email pilihan account picker ke form login Google.
// Akar bug lama: storage dibaca SEKALI saat document_idle,
// padahal user memilih email SESUDAH halaman termuat, jadi
// email tidak pernah sampai ke form dan clipboard selalu jadi
// jalur yang terlihat. Sekarang: dengarkan storage.onChanged +
// pesan langsung dari background, isi dengan native setter agar
// validasi Google mengakuinya, lalu tekan Berikutnya.
(function () {
  var filled = false;
  function log(m) { try { console.log("[SVIP] login: " + m); } catch (e) {} }
  function setNativeValue(input, value) {
    var proto = Object.getPrototypeOf(input);
    var desc = Object.getOwnPropertyDescriptor(proto, "value");
    if (desc && desc.set) desc.set.call(input, value);
    else input.value = value;
  }
  function fill(email, source) {
    if (!email || filled) return false;
    var input = document.querySelector(
      'input[type="email"], input[name="identifier"], #identifierId'
    );
    if (!input) { log("input email belum ada (" + source + ")"); return false; }
    if (input.value && input.value !== email) {
      log("input sudah terisi lain, lewati"); return false;
    }
    input.focus();
    setNativeValue(input, email);
    input.dispatchEvent(new InputEvent("input",
      { bubbles: true, inputType: "insertText", data: email }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
    if (input.value !== email) { log("nilai tidak menempel"); return false; }
    filled = true;
    log("email terisi via " + source);
    setTimeout(function () {
      var next = document.querySelector(
        '#identifierNext button, #identifierNext, button[jsname="LgbsSe"]'
      );
      if (next) { log("tekan Berikutnya"); next.click(); }
      else log("tombol Berikutnya tidak ditemukan");
    }, 350);
    return true;
  }
  function tryFill(email, source) {
    if (fill(email, source)) return;
    var tries = 0;
    var timer = setInterval(function () {
      tries++;
      if (fill(email, source) || tries > 20) clearInterval(timer);
    }, 500);
  }
  try {
    browser.storage.local.get("svipEmail").then(function (data) {
      if (data && data.svipEmail) tryFill(data.svipEmail, "storage-awal");
    });
    browser.storage.onChanged.addListener(function (changes, area) {
      if (area === "local" && changes.svipEmail &&
          changes.svipEmail.newValue) {
        filled = false;
        tryFill(changes.svipEmail.newValue, "storage-change");
      }
    });
    browser.runtime.onMessage.addListener(function (msg) {
      if (msg && msg.svipEmail) {
        filled = false;
        tryFill(msg.svipEmail, "pesan-background");
      }
    });
    log("login.js siap");
  } catch (e) { log("gagal init: " + e); }
})();
