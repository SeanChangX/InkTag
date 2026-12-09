# Security policy

## Reporting a vulnerability

Please report security issues privately through
[GitHub's private vulnerability reporting](https://github.com/SeanChangX/InkTag/security/advisories/new),
not in a public issue. Include the InkTag version, your phone model and Android version, and the
steps to reproduce. You should get a first reply within a week.

## Supported versions

Only the latest release receives fixes.

## Scope

InkTag works offline and has no accounts or servers. The only network request downloads the
tag unlock list from the tag maker when a tag's model is not in the bundled list. Useful reports
include anything that leaks data from the phone, lets another app use InkTag's NFC access, or
puts the unlock codes in logs or shared files.
