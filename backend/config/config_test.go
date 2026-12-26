package config

import "testing"

func TestGetOrigin(t *testing.T) {
	t.Setenv("JAM_PUBLIC_ORIGIN", " https://party.example.com/ ")
	if got := getOrigin("JAM_PUBLIC_ORIGIN"); got != "https://party.example.com" {
		t.Errorf("Expected https://party.example.com, got %q", got)
	}

	t.Setenv("JAM_PUBLIC_ORIGIN", "party.example.com")
	if got := getOrigin("JAM_PUBLIC_ORIGIN"); got != "" {
		t.Errorf("Expected a non-http(s) origin to be ignored, got %q", got)
	}

	// It may live in a folder of a site: https://alac.in/party
	t.Setenv("JAM_PUBLIC_ORIGIN", "https://party.example.com/party/")
	if got := getOrigin("JAM_PUBLIC_ORIGIN"); got != "https://party.example.com/party" {
		t.Errorf("Expected the folder to stay, got %q", got)
	}

	for _, bad := range []string{"https://party.example.com?a=b", "https://party.example.com#frag", "https://user@party.example.com", "https://party.example.com/a/../b"} {
		t.Setenv("JAM_PUBLIC_ORIGIN", bad)
		if got := getOrigin("JAM_PUBLIC_ORIGIN"); got != "" {
			t.Errorf("Expected %q to be ignored, got %q", bad, got)
		}
	}

	t.Setenv("JAM_PUBLIC_ORIGIN", "")
	if got := getOrigin("JAM_PUBLIC_ORIGIN"); got != "" {
		t.Errorf("Expected an unset origin to be empty, got %q", got)
	}
}

func TestGetInt(t *testing.T) {
	t.Setenv("BITCHORD_TEST_INT", "")
	if got := getInt("BITCHORD_TEST_INT", 7); got != 7 {
		t.Errorf("unset = %d, want 7", got)
	}
	t.Setenv("BITCHORD_TEST_INT", "25")
	if got := getInt("BITCHORD_TEST_INT", 7); got != 25 {
		t.Errorf("got %d, want 25", got)
	}
	t.Setenv("BITCHORD_TEST_INT", "  30 ")
	if got := getInt("BITCHORD_TEST_INT", 7); got != 30 {
		t.Errorf("padded value = %d, want 30", got)
	}
	t.Setenv("BITCHORD_TEST_INT", "not-a-number")
	if got := getInt("BITCHORD_TEST_INT", 7); got != 7 {
		t.Errorf("malformed = %d, want fallback 7", got)
	}
}

func TestGetCSV(t *testing.T) {
	t.Setenv("BITCHORD_TEST_CSV", "")
	if got := getCSV("BITCHORD_TEST_CSV", ""); got != nil {
		t.Errorf("empty = %v, want nil", got)
	}
	t.Setenv("BITCHORD_TEST_CSV", "https://a.example, https://b.example")
	got := getCSV("BITCHORD_TEST_CSV", "")
	if len(got) != 2 || got[0] != "https://a.example" || got[1] != "https://b.example" {
		t.Errorf("got %v, want two trimmed origins", got)
	}
	t.Setenv("BITCHORD_TEST_CSV", "a,, ,b")
	got = getCSV("BITCHORD_TEST_CSV", "")
	if len(got) != 2 {
		t.Errorf("blank entries not skipped: %v", got)
	}
	t.Setenv("BITCHORD_TEST_CSV", "")
	got = getCSV("BITCHORD_TEST_CSV", "x,y")
	if len(got) != 2 {
		t.Errorf("fallback not used: %v", got)
	}
}

func TestGetBool(t *testing.T) {
	t.Setenv("BITCHORD_TEST_BOOL", "")
	if got := getBool("BITCHORD_TEST_BOOL", true); got != true {
		t.Errorf("unset = %v, want fallback true", got)
	}
	t.Setenv("BITCHORD_TEST_BOOL", "true")
	if got := getBool("BITCHORD_TEST_BOOL", false); got != true {
		t.Errorf("got %v, want true", got)
	}
	t.Setenv("BITCHORD_TEST_BOOL", "0")
	if got := getBool("BITCHORD_TEST_BOOL", true); got != false {
		t.Errorf("got %v, want false", got)
	}
	t.Setenv("BITCHORD_TEST_BOOL", "yes-please")
	if got := getBool("BITCHORD_TEST_BOOL", true); got != true {
		t.Errorf("malformed = %v, want fallback true", got)
	}
}

func TestIsAllowedOrigin(t *testing.T) {
	old := AllowedOrigins
	AllowedOrigins = []string{"https://app.example", "https://admin.example"}
	defer func() { AllowedOrigins = old }()

	if !IsAllowedOrigin("https://app.example") {
		t.Errorf("listed origin rejected")
	}
	if IsAllowedOrigin("https://evil.example") {
		t.Errorf("unlisted origin allowed")
	}
	if IsAllowedOrigin("") {
		t.Errorf("empty origin allowed")
	}
}

func TestAvatarHosts(t *testing.T) {
	for address, want := range map[string]bool{
		"https://lh3.googleusercontent.com/a/x=s96-c": true, "https://cdn.discordapp.com/avatars/1/2.png": true, "https://alac.in/x.png": true,
		"http://lh3.googleusercontent.com/a": false, "https://evil.example/x.png": false, "https://evilgoogleusercontent.com/x": false,
		"https://googleusercontent.com@evil.example/x": false, "https://a@googleusercontent.com/x": false, "//alac.in/x": false, "": false,
	} {
		if got := IsAvatarHost(address); got != want {
			t.Errorf("IsAvatarHost(%q) = %v", address, got)
		}
	}
}
