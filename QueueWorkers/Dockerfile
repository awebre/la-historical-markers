FROM mcr.microsoft.com/dotnet/sdk:11.0-resolute-aot AS build
WORKDIR /src
COPY Core/*.csproj Core/
COPY QueueWorkers/*.csproj QueueWorkers/
RUN dotnet restore QueueWorkers -r linux-x64 -p:PublishAot=true
COPY Core/ Core/
COPY QueueWorkers/ QueueWorkers/
RUN dotnet publish QueueWorkers --no-restore -c Release -r linux-x64 -p:PublishAot=true -o /out \
    && find /out -type f \( -name '*.dbg' -o -name '*.pdb' \) -delete

FROM mcr.microsoft.com/dotnet/runtime-deps:11.0-resolute-chiseled-extra
WORKDIR /app
COPY --from=build /out .
USER $APP_UID
ENTRYPOINT ["./LAHistoricalMarkers.QueueWorkers"]
