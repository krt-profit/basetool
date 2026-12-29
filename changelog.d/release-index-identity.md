### Security

- **Release images.** CI verifies both image architectures and signs all six release digests before applying release tags. Promotions fail if the registry returns a different digest.
